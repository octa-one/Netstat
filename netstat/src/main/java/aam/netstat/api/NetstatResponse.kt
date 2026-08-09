package aam.netstat.api

import aam.netstat.api.NetstatResponse.Companion.fromBody


/**
 * Captured response metadata. The body is not held inline — callers pass a [bodyRef] pointing to
 * bytes already persisted via [NetstatInitializer.writeBody], along with the size and an optional
 * text preview. External callers with raw bytes can use [fromBody], which handles persistence.
 */
class NetstatResponse(
    val code: Int,
    val headers: Map<String, List<String>>,
    val bodyRef: String? = null,
    val bodySize: Long = 0L,
    val bodyPreview: String? = null,
    val contentType: String? = null,
    val durationMs: Long,
) {
    companion object {
        @JvmStatic
        fun fromBody(
            code: Int,
            headers: Map<String, List<String>> = emptyMap(),
            body: ByteArray? = null,
            contentType: String? = null,
            durationMs: Long = 0L,
        ): NetstatResponse = NetstatResponse(
            code = code,
            headers = headers,
            bodyRef = body?.let { NetstatInitializer.writeBody(it) },
            bodySize = body?.size?.toLong() ?: 0L,
            bodyPreview = NetstatInitializer.extractBodyPreview(body),
            contentType = contentType,
            durationMs = durationMs,
        )
    }
}
