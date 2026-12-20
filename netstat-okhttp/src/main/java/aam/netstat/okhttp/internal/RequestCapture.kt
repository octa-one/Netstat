package aam.netstat.okhttp.internal

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.BodyOmitted
import okhttp3.Headers
import okhttp3.Request
import okhttp3.RequestBody

/**
 * Reads what a request says about itself, for either interceptor.
 *
 * A request body is not a file to be read but host code that produces one, and capturing it means
 * running that code a second time, ahead of the real send. So it is run only when it says it can be
 * repeated and how much it will produce:
 *
 * - a one-shot or duplex body never — the upload itself would have nothing left to send;
 * - a body of unknown length never — that is how a stream is usually wrapped, and few of those
 *   remember to declare themselves one-shot;
 * - a very large one never — it would be produced twice for a copy that is cut anyway.
 *
 * What was left out, and why, is recorded ([BodyOmitted]) for the body screen to say. Nothing here
 * throws: a full disk or a body that fails is a body missing from the capture, not a failed call.
 *
 * Still possible: a body that declares a length, reads one stream and does not override
 * `isOneShot`. It breaks OkHttp's own retries the same way, and cannot be told from a sound one.
 */
internal class RequestCapture(
    private val config: NetstatConfig,
    private val bodyStorage: BodyStorage,
) {

    fun capture(request: Request): NetstatRequest {
        val body = request.body
        val kept = body?.let { store(it) }
        return NetstatRequest(
            method = request.method,
            url = request.url.toString(),
            headers = redactHeaders(request.headers),
            bodyRef = kept?.result?.ref,
            bodySize = kept?.result?.size ?: 0L,
            bodyPreview = kept?.result?.preview,
            contentType = runCatching { body?.contentType()?.toString() }.getOrNull(),
            bodyTruncated = kept?.result?.truncated ?: false,
            bodyFullSize = kept?.result?.fullSize ?: kept?.declaredSize,
            bodyOmitted = kept?.omitted,
        )
    }

    fun redactHeaders(headers: Headers): Map<String, List<String>> {
        val result = mutableMapOf<String, List<String>>()
        for (name in headers.names()) {
            if (config.redactHeaders.any { it.equals(name, ignoreCase = true) }) {
                result[name] = listOf("**")
            } else {
                result[name] = headers.values(name)
            }
        }
        return result
    }

    private class Kept(
        val result: BodyStorage.WriteResult? = null,
        val omitted: String? = null,
        val declaredSize: Long? = null,
    )

    private fun store(body: RequestBody): Kept = try {
        val length = body.contentLength()
        when {
            body.isDuplex() || body.isOneShot() || length < 0 ->
                Kept(omitted = BodyOmitted.STREAMING, declaredSize = length.takeIf { it >= 0 })
            length > maxOf(config.maxBodySize, MAX_REPEATED_BYTES) ->
                Kept(omitted = BodyOmitted.TOO_LARGE, declaredSize = length)
            else -> Kept(bodyStorage.writeStream(maxBytes = config.maxBodySize) { body.writeTo(it) })
        }
    } catch (_: Throwable) {
        Kept(omitted = BodyOmitted.FAILED)
    }

    private companion object {
        /** The largest body produced a second time only to be captured, whatever the storage cap. */
        const val MAX_REPEATED_BYTES = 8L * 1024 * 1024
    }
}
