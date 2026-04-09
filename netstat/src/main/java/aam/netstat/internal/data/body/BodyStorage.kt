package aam.netstat.internal.data.body

import android.content.Context
import okio.buffer
import okio.sink
import okio.source
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class BodyStorage @Inject constructor(context: Context) {

    private val dir = File(context.filesDir, "netstat_bodies").apply { mkdirs() }

    fun write(bytes: ByteArray): String {
        val ref = generateRef()
        val file = File(dir, ref)
        file.sink().buffer().use { it.write(bytes) }
        return ref
    }

    fun read(ref: String): File? {
        val file = File(dir, ref)
        return if (file.exists()) file else null
    }

    fun readBytes(ref: String): ByteArray? {
        val file = read(ref) ?: return null
        return file.source().buffer().use { it.readByteArray() }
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
