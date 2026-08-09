package aam.netstat.api

import aam.netstat.api.NetstatRequest.Companion.fromBody


/**
 * Captured request metadata. The body is not held inline — callers pass a [bodyRef] pointing to
 * bytes already persisted via [NetstatInitializer.writeBody], along with the size and an optional
 * text preview. External callers with raw bytes can use [fromBody], which handles persistence.
 */
class NetstatRequest(
    val method: String,
    val url: String,
    val headers: Map<String, List<String>>,
    val bodyRef: String? = null,
    val bodySize: Long = 0L,
    val bodyPreview: String? = null,
    val contentType: String? = null,
) {
    companion object {
        @JvmStatic
        fun fromBody(
            method: String,
            url: String,
            headers: Map<String, List<String>> = emptyMap(),
            body: ByteArray? = null,
            contentType: String? = null,
        ): NetstatRequest = NetstatRequest(
            method = method,
            url = url,
            headers = headers,
            bodyRef = body?.let { NetstatInitializer.writeBody(it) },
            bodySize = body?.size?.toLong() ?: 0L,
            bodyPreview = NetstatInitializer.extractBodyPreview(body),
            contentType = contentType,
        )
    }
}
