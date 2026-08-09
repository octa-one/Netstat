package aam.netstat.internal.data.body

import aam.netstat.internal.data.body.BodyStorage.Companion.BODY_PREVIEW_SIZE
import android.content.Context
import androidx.annotation.RestrictTo
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import okio.sink
import okio.source
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class BodyStorage @Inject internal constructor(context: Context) {

    private val dir = File(context.filesDir, "netstat_bodies").apply { mkdirs() }

    fun write(bytes: ByteArray): String {
        val ref = generateRef()
        val file = File(dir, ref)
        file.sink().buffer().use { it.write(bytes) }
        return ref
    }

    /**
     * Streams bytes into a body file via [writer], which is given a [BufferedSink] to push bytes
     * into (e.g. `body.writeTo(sink)`). Captures the first [BODY_PREVIEW_SIZE] bytes for preview
     * and enforces [maxBytes] by discarding the overflow — the full body is never held in memory.
     *
     * Returns `null` if [writer] produced no bytes; the file is cleaned up in that case.
     */
    fun writeStream(maxBytes: Long = Long.MAX_VALUE, writer: (BufferedSink) -> Unit): WriteResult? {
        val ref = generateRef()
        val file = File(dir, ref)
        val previewBuffer = Buffer()
        var size = 0L

        file.sink().use { rawSink ->
            val capturing = object : ForwardingSink(rawSink) {
                override fun write(source: Buffer, byteCount: Long) {
                    // Non-destructively copy the first BODY_PREVIEW_SIZE bytes for preview.
                    val previewRoom = BODY_PREVIEW_SIZE.toLong() - previewBuffer.size
                    if (previewRoom > 0) {
                        source.copyTo(previewBuffer, 0L, minOf(byteCount, previewRoom))
                    }
                    // Persist up to maxBytes; drop the overflow without buffering it.
                    val remaining = maxBytes - size
                    if (remaining <= 0) {
                        source.skip(byteCount)
                        return
                    }
                    val toWrite = minOf(byteCount, remaining)
                    super.write(source, toWrite)
                    size += toWrite
                    if (toWrite < byteCount) {
                        source.skip(byteCount - toWrite)
                    }
                }
            }
            capturing.buffer().use { bufferedSink ->
                writer(bufferedSink)
            }
        }

        if (size == 0L && previewBuffer.size == 0L) {
            file.delete()
            return null
        }

        val preview = if (previewBuffer.size > 0L) {
            String(previewBuffer.readByteArray(), Charsets.UTF_8)
        } else {
            null
        }

        return WriteResult(ref, size, preview)
    }

    /**
     * Opens a body file that is written to over time rather than in one pass — the response of a
     * `text/event-stream`, whose bytes arrive for as long as the app keeps reading.
     *
     * The ref is usable immediately, so the transaction row can point at the file while it is still
     * growing; readers see whatever has been flushed so far.
     */
    fun openAppend(maxBytes: Long = Long.MAX_VALUE): Appender = Appender(File(dir, generateRef()), maxBytes)

    /**
     * A body file being appended to. Not thread-safe: the stream that owns it is read by one
     * consumer at a time, which is the only thing that writes here.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    class Appender internal constructor(private val file: File, private val maxBytes: Long) {
        val ref: String = file.name
        private val sink = file.sink().buffer()
        private val previewBuffer = Buffer()

        /** Bytes accepted so far. Stops growing once [maxBytes] is reached; the overflow is dropped. */
        var size: Long = 0L
            private set

        fun write(data: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            val room = maxBytes - size
            if (room <= 0) return
            val toWrite = minOf(length.toLong(), room).toInt()
            val previewRoom = BODY_PREVIEW_SIZE - previewBuffer.size
            if (previewRoom > 0) {
                previewBuffer.write(data, offset, minOf(toWrite.toLong(), previewRoom).toInt())
            }
            sink.write(data, offset, toWrite)
            size += toWrite
        }

        /** Makes everything written so far visible to readers of [ref]. */
        fun flush() {
            runCatching { sink.flush() }
        }

        fun preview(): String? =
            previewBuffer.takeIf { it.size > 0 }?.let { String(it.snapshot().toByteArray(), Charsets.UTF_8) }

        fun close() {
            runCatching { sink.close() }
        }
    }

    internal fun read(ref: String): File? {
        val file = File(dir, ref)
        return if (file.exists()) file else null
    }

    internal fun readBytes(ref: String): ByteArray? {
        val file = read(ref) ?: return null
        return file.source().buffer().use { it.readByteArray() }
    }

    internal fun delete(ref: String) {
        File(dir, ref).delete()
    }

    internal fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Deletes body files no row points at, given the refs the database still names.
     *
     * A ref is a string in a column and a body is a file, with nothing linking the two: a row
     * deleted without its file, or a file written for a row whose insert never landed, leaves bytes
     * on disk that nothing will read and nothing will reclaim. Both happen in normal operation —
     * every capture path writes the file first and inserts the row after, and swallows the failure
     * if the insert throws — so this runs once per process start rather than as error handling.
     *
     * @param writtenBefore excludes files the current run may still be filling in. A body younger
     *   than this is not evidence of an orphan; its row may simply not have been written yet.
     * @return how many files were removed.
     */
    internal fun pruneOrphans(referenced: Set<String>, writtenBefore: Long): Int {
        val files = dir.listFiles() ?: return 0
        val orphans = orphansOf(files.map { it.name to it.lastModified() }, referenced, writtenBefore)
        return orphans.count { File(dir, it).delete() }
    }

    private fun generateRef(): String = "${UUID.randomUUID()}.body"

    data class WriteResult(val ref: String, val size: Long, val preview: String?)

    companion object {
        const val BODY_PREVIEW_SIZE = 8192

        /**
         * Which of [files] (name to last-modified) [pruneOrphans] should delete: unreferenced and
         * old enough that its row would already have been written. Separated from the filesystem so
         * the two rules can be pinned by a test — the age rule especially, which is not obvious and
         * whose absence would delete a body out from under a capture in progress.
         */
        internal fun orphansOf(
            files: List<Pair<String, Long>>,
            referenced: Set<String>,
            writtenBefore: Long,
        ): List<String> = files
            .filter { (name, modifiedAt) -> name !in referenced && modifiedAt < writtenBefore }
            .map { (name, _) -> name }

        fun extractPreview(bytes: ByteArray?): String? {
            if (bytes == null || bytes.isEmpty()) return null
            val previewBytes = if (bytes.size > BODY_PREVIEW_SIZE) bytes.copyOf(BODY_PREVIEW_SIZE) else bytes
            return String(previewBytes, Charsets.UTF_8)
        }
    }
}
