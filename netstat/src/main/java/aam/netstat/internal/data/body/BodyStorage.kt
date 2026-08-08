package aam.netstat.internal.data.body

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

    private fun generateRef(): String = "${UUID.randomUUID()}.body"

    data class WriteResult(val ref: String, val size: Long, val preview: String?)

    companion object {
        const val BODY_PREVIEW_SIZE = 8192

        fun extractPreview(bytes: ByteArray?): String? {
            if (bytes == null || bytes.isEmpty()) return null
            val previewBytes = if (bytes.size > BODY_PREVIEW_SIZE) bytes.copyOf(BODY_PREVIEW_SIZE) else bytes
            return String(previewBytes, Charsets.UTF_8)
        }
    }
}
