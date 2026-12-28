package aam.netstat.okhttp.internal

import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.util.runSuspendCatching
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Applies the mock rules made in the inspector.
 *
 * An application interceptor, because a network one has to make the real call. It sits right after
 * [NetstatErrorInterceptor], which already records an answer that never touched the network and an
 * exception, so all that is added to the row here is its mark. Being above OkHttp's own logic, a
 * mocked 3xx is not followed and a mocked 401 does not reach the client's authenticator.
 *
 * Rules apply while capture is paused too: pausing the record must not change what the app is sent.
 */
internal class NetstatMockInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // A socket is not a call to answer.
        if (request.header("Upgrade").equals("websocket", ignoreCase = true)) return chain.proceed(request)
        val rule = NetstatRuntime.findMock(
            request.method,
            request.url.toString(),
            request.body?.contentType()?.toString(),
        ) { bodyOf(request) } ?: return chain.proceed(request)

        request.tag(NetstatTransactionId::class.java)?.let { row ->
            NetstatRuntime.ioScope().launchCaptureWrite {
                runSuspendCatching { NetstatRuntime.repository().markMocked(row.id) }
            }
        }
        hold(chain, rule.delayMs)
        rule.exception(request.url.host)?.let { throw it }
        return if (rule.code == null) chain.proceed(request) else answer(request, rule)
    }

    /** Waits in short steps, so that a cancelled call, or one past its call timeout, ends at once. */
    private fun hold(chain: Interceptor.Chain, delayMs: Long) {
        val until = System.nanoTime() + delayMs * 1_000_000
        while (true) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            val left = (until - System.nanoTime()) / 1_000_000
            if (left <= 0) return
            try {
                Thread.sleep(left.coerceAtMost(STEP_MS))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("interrupted")
            }
        }
    }

    private fun answer(request: Request, rule: MockRule): Response {
        val headers = Headers.Builder()
        for ((name, values) in rule.headers) {
            // A name OkHttp refuses would otherwise throw out of the app's call.
            for (value in values) runCatching { headers.addUnsafeNonAscii(name, value) }
        }
        val built = headers.build()
        val type = built["Content-Type"]?.toMediaTypeOrNull()
        val bytes = if (request.method == "HEAD") ByteArray(0) else {
            rule.body.toByteArray(type?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
        }
        val now = System.currentTimeMillis()
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(checkNotNull(rule.code))
            .message(rule.reason)
            .headers(built)
            .body(bytes.toResponseBody(type))
            .sentRequestAtMillis(now)
            .receivedResponseAtMillis(now)
            .build()
    }

    /** The body, when producing it once more costs nothing: the rules of [RequestCapture]. */
    private fun bodyOf(request: Request): ByteArray? = runCatching {
        request.body
            ?.takeUnless { it.isDuplex() || it.isOneShot() || it.contentLength() !in 1..MAX_INSPECT_BYTES }
            ?.let { body -> Buffer().also(body::writeTo).readByteArray() }
    }.getOrNull()

    private companion object {
        const val STEP_MS = 50L

        /** Larger than any GraphQL envelope worth parsing; core looks no further either. */
        const val MAX_INSPECT_BYTES = 512L * 1024
    }
}
