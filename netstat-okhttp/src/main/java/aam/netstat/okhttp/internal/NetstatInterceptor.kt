package aam.netstat.okhttp.internal

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.notification.NetstatNotificationManager
import aam.netstat.internal.util.CertificateSerializer
import aam.netstat.internal.util.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import okhttp3.CertificatePinner
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

internal class NetstatInterceptor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val scope: CoroutineScope,
    private val notificationManager: NetstatNotificationManager,
    private val bodyStorage: BodyStorage,
    /**
     * The client's pinner, when the caller handed it over. A network interceptor cannot reach the
     * OkHttpClient it runs on, so null here means "pinning state unknown" and is stored as such —
     * never as an unpinned host.
     */
    private val certificatePinner: CertificatePinner? = null,
) : Interceptor {

    private val requestCapture = RequestCapture(config, bodyStorage)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // Paused after the application layer opened this call's row: finish it, or it stays running.
        if (NetstatRuntime.isPaused && request.tag(NetstatTransactionId::class.java) == null) {
            return chain.proceed(request)
        }

        if (shouldSkip(request)) return chain.proceed(request)

        // The application interceptor captured the request first and persisted its body, so the body
        // is reused rather than read and written twice. Its headers are not: OkHttp adds Host,
        // Content-Type, Content-Length, Accept-Encoding and User-Agent between the two layers, and
        // what this layer sees is what actually went on the wire.
        val netstatRequest = request.tag(NetstatCapturedRequest::class.java)?.request
            ?.withHeaders(requestCapture.redactHeaders(request.headers))
            ?: requestCapture.capture(request)
        val callerTags = request.tag(NetstatTags::class.java)?.tags ?: NetstatRuntime.currentTags()
        val tags = callerTags + evaluateTagRules(netstatRequest, null)
        val transactionTag = request.tag(NetstatTransactionId::class.java)
        val transactionId = transactionTag?.id
        // Taken at the application layer when it saw the call first, so the duration covers DNS,
        // connect and TLS too — the time the app actually waited, not just this hop's exchange.
        val startNanos = transactionTag?.startedAtNanos ?: System.nanoTime()
        // Held rather than looked up at the end: the listener leaves the registry at callEnd, which
        // OkHttp fires inside the very read() that reaches the end of the body.
        val listener = CallTimingRegistry.get(chain.call())

        // The listener is shared by every hop of the call, so its body-end time can still be the
        // previous hop's (a redirect's 3xx, closed unread) when this hop ends without reaching EOF.
        val hopStartNanos = System.nanoTime()
        val response = chain.proceed(request)

        // Extract TLS + protocol info — available because this runs as a network interceptor.
        // Note: connection().protocol() is the HTTP/ALPN protocol (h2, http/1.1), while
        // handshake().tlsVersion is the real TLS version (TLSv1.3) — they are distinct fields.
        val httpProtocol = chain.connection()?.protocol()?.toString()
        val handshake = chain.connection()?.handshake()
        val tlsVersion = handshake?.tlsVersion?.javaName
        val cipherSuite = handshake?.cipherSuite?.javaName
        val certificateChain = runCatching {
            handshake?.peerCertificates?.let { CertificateSerializer.serialize(it) }
        }.getOrNull()
        val pinning = runCatching {
            PinningCapturer.capture(certificatePinner, request.url.host, handshake?.peerCertificates)
        }.getOrNull()

        val contentType = response.header("Content-Type")

        val code = response.code
        val responseHeaders = requestCapture.redactHeaders(response.headers)
        val wireEncoding = response.header("Content-Encoding")

        // Everything else is recorded when the app is done with the body: the bytes are copied as
        // it reads them, and the row completes at the end of the stream, on close, or on a failed
        // read — with the duration and transfer time of the whole exchange, not just its headers.
        return ResponseBodyTee(bodyStorage, config.maxBodySize).tee(response) { body, error ->
            // Runs inside the app's read() or close(): note the time, defer everything else.
            val endNanos = listener?.responseBodyEndNanos?.takeIf { it != 0L && it >= hopStartNanos }
                ?: System.nanoTime()
            val durationMs = elapsedMs(startNanos, endNanos)
            val timings = listener?.snapshot(transactionTag?.startedAtNanos)
            scope.launchCaptureWrite {
                // Don't crash the app for logging failures.
                runSuspendCatching {
                    val stored = decodeStoredBody(body, wireEncoding)
                    val netstatResponse = NetstatResponse(
                        code = code,
                        headers = responseHeaders,
                        bodyRef = stored.ref,
                        bodySize = stored.size,
                        bodyPreview = stored.preview,
                        contentType = contentType,
                        durationMs = durationMs,
                        bodyTruncated = stored.truncated,
                        bodyFullSize = stored.fullSize,
                    )
                    val allTags = (tags + evaluateTagRules(netstatRequest, netstatResponse)).distinct()
                    val errorType = error?.javaClass?.simpleName
                    if (transactionId != null) {
                        repository.completeHttpTransaction(
                            transactionId, netstatRequest, netstatResponse, allTags, tlsVersion,
                            cipherSuite, httpProtocol, errorType = errorType,
                            errorMessage = error?.message, certificateChain = certificateChain,
                            timings = timings, pinning = pinning, bodyClosedAt = stored.closedAt(error),
                        )
                    } else {
                        repository.saveHttpTransaction(
                            netstatRequest, netstatResponse, allTags, tlsVersion, cipherSuite,
                            httpProtocol, errorType = errorType, errorMessage = error?.message,
                            certificateChain = certificateChain, timings = timings, pinning = pinning,
                            bodyClosedAt = stored.closedAt(error),
                        )
                    }
                    notificationManager.onCaptured(netstatRequest, netstatResponse, failed = error != null)
                }
            }
        }
    }

    /**
     * The stored body in the form the UI reads. A network interceptor sees the bytes before
     * OkHttp's transparent decompression, so a gzip body is kept as it came off the wire and
     * inflated here, file to file, once the exchange is over — never in memory, and capped again
     * on the way out, since a small gzip can inflate to anything. Other encodings are kept raw.
     */
    private fun decodeStoredBody(body: CapturedBody, wireEncoding: String?): CapturedBody {
        val ref = body.ref ?: return body
        if (!wireEncoding.equals("gzip", ignoreCase = true)) return body
        val inflated = bodyStorage.inflateGzip(ref, config.maxBodySize) ?: return body
        bodyStorage.delete(ref)
        // Where the app stopped is reported in the bytes on screen, not the compressed ones.
        // A body the app left early ends short as well, but that is the app's doing, not the cap's.
        val truncated = body.truncated || (body.complete && inflated.truncated)
        return CapturedBody(
            inflated.ref, inflated.size, inflated.preview, body.complete, inflated.size, truncated,
            // Less than was kept means the trailer is not the whole story: several gzip members, or
            // more than 4 GB.
            fullSize = body.inflatedSize()?.takeIf { truncated && it > inflated.size },
        )
    }

    internal fun shouldSkip(request: Request): Boolean {
        // A WebSocket upgrade is recorded by NetstatWebSocketListener, as the connection it becomes.
        // Captured here as well it left a second, plain-HTTP row behind that never completed.
        if (request.header("Upgrade").equals("websocket", ignoreCase = true)) return true
        val url = request.url
        val path = url.encodedPath
        val host = url.host
        return config.skipPaths.any { it.containsMatchIn(path) } ||
            config.skipDomains.any { it.containsMatchIn(host) }
    }

    internal fun evaluateTagRules(request: NetstatRequest, response: NetstatResponse?): List<String> {
        return config.tagRules.filter { rule ->
            // A predicate is host code, and this runs inside the app's call: a rule that throws
            // does not match.
            runCatching {
                val pathMatch = rule.pathPattern?.containsMatchIn(request.url) ?: true
                val methodMatch = rule.method?.equals(request.method, ignoreCase = true) ?: true
                val statusMatch = rule.statusCodeRange?.let { range ->
                    response?.code?.let { it in range } ?: false
                } ?: true
                val predicateMatch = rule.predicate?.invoke(request, response) ?: true
                pathMatch && methodMatch && statusMatch && predicateMatch
            }.getOrDefault(false)
        }.map { it.tag }
    }

    private fun elapsedMs(startNanos: Long, endNanos: Long): Long =
        ((endNanos - startNanos) / 1_000_000L).coerceAtLeast(0L)

    private fun NetstatRequest.withHeaders(headers: Map<String, List<String>>) = NetstatRequest(
        method = method,
        url = url,
        headers = headers,
        bodyRef = bodyRef,
        bodySize = bodySize,
        bodyPreview = bodyPreview,
        contentType = contentType,
        bodyTruncated = bodyTruncated,
        bodyFullSize = bodyFullSize,
        bodyOmitted = bodyOmitted,
    )
}
