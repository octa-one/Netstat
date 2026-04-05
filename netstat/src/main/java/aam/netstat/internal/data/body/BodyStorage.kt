package aam.netstat.internal.data.body

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.UUID

internal class BodyStorage(context: Context) {

    private val dir = File(context.filesDir, "netstat_bodies").apply { mkdirs() }

    fun write(inputStream: InputStream): String {
        val ref = generateRef()
        val file = File(dir, ref)
        file.outputStream().buffered().use { out ->
            inputStream.copyTo(out)
        }
        return ref
    }

    fun write(bytes: ByteArray): String {
        val ref = generateRef()
        val file = File(dir, ref)
        file.writeBytes(bytes)
        return ref
    }

    fun read(ref: String): File? {
        val file = File(dir, ref)
        return if (file.exists()) file else null
    }

    fun readBytes(ref: String): ByteArray? {
        return read(ref)?.readBytes()
    }

    fun delete(ref: String) {
        File(dir, ref).delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun generateRef(): String = "${UUID.randomUUID()}.body"

    companion object {
        const val BODY_PREVIEW_SIZE = 8192

        fun extractPreview(bytes: ByteArray?): String? {
            if (bytes == null || bytes.isEmpty()) return null
            val previewBytes = if (bytes.size > BODY_PREVIEW_SIZE) bytes.copyOf(BODY_PREVIEW_SIZE) else bytes
            return String(previewBytes, Charsets.UTF_8)
        }
    }
}
