package aam.netstat.internal.data.body

import aam.netstat.internal.data.body.BodyStorage.Companion.BODY_PREVIEW_SIZE
import android.content.Context
import androidx.annotation.RestrictTo
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.GzipSource
import okio.buffer
import okio.sink
import okio.source
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class BodyStorage @Inject internal constructor(context: Context) {

    private val dir = File(context.filesDir, "netstat_bodies").apply { mkdirs() }

    public fun write(bytes: ByteArray): String {
        val ref = generateRef()
        val file = File(dir, ref)
        deletingOnFailure(file) { file.sink().buffer().use { it.write(bytes) } }
        return ref
    }

    /**
     * Swaps the content of [ref] for [bytes], keeping the ref. Written beside it and renamed over it,
     * so a reader sees the old body or the new one and never half of either.
     */
    internal fun replace(ref: String, bytes: ByteArray) {
        val temp = File(dir, "$ref.tmp")
        deletingOnFailure(temp) {
            temp.sink().buffer().use { it.write(bytes) }
            if (!temp.renameTo(File(dir, ref))) throw IOException("could not replace a stored body")
        }
    }

    /** What the body files take on disk, for the storage limit. */
    internal fun totalBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    /** A write that throws (a full disk, a body that fails halfway) leaves no file behind. */
    private inline fun <T> deletingOnFailure(file: File, block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        file.delete()
        throw e
    }

    /**
     * Streams bytes into a body file via [writer], which is given a [BufferedSink] to push bytes
     * into (e.g. `body.writeTo(sink)`). Captures the first [BODY_PREVIEW_SIZE] bytes for preview
     * and enforces [maxBytes] by discarding the overflow — the full body is never held in memory.
     *
     * Returns `null` if [writer] produced no bytes; the file is cleaned up in that case.
     */
    public fun writeStream(maxBytes: Long = Long.MAX_VALUE, writer: (BufferedSink) -> Unit): WriteResult? {
        val ref = generateRef()
        val file = File(dir, ref)
        val previewBuffer = Buffer()
        var size = 0L
        var total = 0L

        deletingOnFailure(file) { file.sink().use { rawSink ->
            val capturing = object : ForwardingSink(rawSink) {
                override fun write(source: Buffer, byteCount: Long) {
                    total += byteCount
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
        } }

        if (size == 0L && previewBuffer.size == 0L) {
            file.delete()
            return null
        }

        val preview = if (previewBuffer.size > 0L) {
            String(previewBuffer.readByteArray(), Charsets.UTF_8)
        } else {
            null
        }

        return WriteResult(ref, size, preview, truncated = total > size, fullSize = total)
    }

    /**
     * Opens a body file that is written to over time rather than in one pass: a response,
     * whose bytes arrive as the app reads them.
     */
    public fun openAppend(maxBytes: Long = Long.MAX_VALUE): Appender = Appender(File(dir, generateRef()), maxBytes)

    /**
     * A body file being appended to.
     *
     * Synchronized, because an app may read a response on one thread and close it from another.
     * Okio's buffered sink is not thread-safe, and a close that lands inside a write throws out of
     * the write, which is the app's own `read()`.
     */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public class Appender internal constructor(private val file: File, private val maxBytes: Long) {
        public val ref: String = file.name
        private val sink = file.sink().buffer()
        private val previewBuffer = Buffer()

        /** Bytes offered so far, kept or not. */
        public var received: Long = 0L
            private set

        /** Bytes accepted so far. Stops growing once [maxBytes] is reached; the overflow is dropped. */
        public var size: Long = 0L
            private set

        @Synchronized
        public fun write(data: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            received += length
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
        @Synchronized
        public fun flush() {
            runCatching { sink.flush() }
        }

        @Synchronized
        public fun preview(): String? =
            previewBuffer.takeIf { it.size > 0 }?.let { String(it.snapshot().toByteArray(), Charsets.UTF_8) }

        @Synchronized
        public fun close() {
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

    public fun delete(ref: String) {
        File(dir, ref).delete()
    }

    /**
     * Inflates the gzip body at [ref] into a new body file, capped at [maxBytes], and returns it —
     * or null when nothing could be inflated. The input is left in place for the caller to delete.
     *
     * A body cut off at the capture cap is a gzip stream without its end; whatever inflated before
     * the stream ran out is kept, which is the prefix the cap promised.
     */
    public fun inflateGzip(ref: String, maxBytes: Long = Long.MAX_VALUE): WriteResult? {
        val input = read(ref) ?: return null
        var cut = false
        return runCatching {
            writeStream(maxBytes) { sink ->
                GzipSource(input.source()).buffer().use { gzip ->
                    try {
                        // Stop pulling once the cap is met: a small gzip can inflate to anything.
                        var total = 0L
                        while (total < maxBytes) {
                            val read = gzip.read(sink.buffer, minOf(8192L, maxBytes - total))
                            if (read == -1L) break
                            total += read
                            sink.emitCompleteSegments()
                        }
                        cut = total >= maxBytes && !gzip.exhausted()
                    } catch (_: EOFException) {
                        // Truncated input: keep what inflated.
                        cut = true
                    }
                }
            }
            // How large it would have been, the gzip trailer says to whoever saw it go by; inflating the
            // rest only to count it is not worth it.
        }.getOrNull()?.copy(truncated = cut, fullSize = null)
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

    /**
     * [size] is what was stored. [truncated] says the body was longer, and [fullSize] how long, when
     * that is known.
     */
    public data class WriteResult(
        val ref: String,
        val size: Long,
        val preview: String?,
        val truncated: Boolean = false,
        val fullSize: Long? = null,
    )

    public companion object {
        public const val BODY_PREVIEW_SIZE: Int = 8192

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

        internal fun extractPreview(bytes: ByteArray?): String? {
            if (bytes == null || bytes.isEmpty()) return null
            val previewBytes = if (bytes.size > BODY_PREVIEW_SIZE) bytes.copyOf(BODY_PREVIEW_SIZE) else bytes
            return String(previewBytes, Charsets.UTF_8)
        }
    }
}
