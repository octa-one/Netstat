package aam.netstat.okhttp.internal

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.data.PhaseTimingResult
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.notification.NetstatNotificationManager
import aam.netstat.internal.protocol.isEventStream
import aam.netstat.internal.util.CertificateSerializer
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.CertificatePinner
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.GzipSource
import okio.buffer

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

    override fun intercept(chain: Interceptor.Chain): Response {
        if (NetstatRuntime.isPaused) return chain.proceed(chain.request())

        val request = chain.request()

        if (shouldSkip(request)) return chain.proceed(request)

        // If the application interceptor already captured (and persisted) the request body, reuse
        // it — otherwise this would re-read the OkHttp body and write a second orphaned file.
        val netstatRequest = request.tag(NetstatCapturedRequest::class.java)?.request
            ?: captureRequest(request)
        val callerTags = request.tag(NetstatTags::class.java)?.tags ?: NetstatRuntime.currentTags()
        val tags = callerTags + evaluateTagRules(netstatRequest, null)
        val transactionId = request.tag(NetstatTransactionId::class.java)?.id

        val startMs = SystemClock.elapsedRealtime()
        val response = chain.proceed(request)
        val durationMs = SystemClock.elapsedRealtime() - startMs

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
        val pinning = PinningCapturer.capture(
            certificatePinner,
            request.url.host,
            handshake?.peerCertificates,
        )

        val contentType = response.header("Content-Type")

        // A server-sent-events response has no end until the server or the app says so. Reading it
        // to completion here — which is what every other body does — would block this call for the
        // life of the stream and hand the app a response it can only replay. It is teed instead,
        // or, when the bytes are compressed and cannot be, left alone entirely.
        if (isEventStream(contentType)) {
            return captureEventStream(
                chain, response, netstatRequest, tags, transactionId, durationMs, contentType,
                tlsVersion, cipherSuite, httpProtocol, certificateChain, pinning,
                CallTimingRegistry.peek(chain.call()),
                capturable = !isContentEncoded(response),
            )
        }

        val responseBodyBytes = readResponseBody(response)

        // Read per-phase timing captured by the event listener (present only when the client was
        // configured via configureOkHttp). Peeked after the body read so transfer timing is final.
        val timings = CallTimingRegistry.peek(chain.call())

        val netstatResponse = NetstatResponse(
            code = response.code,
            headers = redactHeaders(response.headers),
            bodyRef = responseBodyBytes?.let { bodyStorage.write(it) },
            bodySize = responseBodyBytes?.size?.toLong() ?: 0L,
            bodyPreview = BodyStorage.extractPreview(responseBodyBytes),
            contentType = contentType,
            durationMs = durationMs,
        )

        val allTags = tags + evaluateTagRules(netstatRequest, netstatResponse) - tags.toSet()
        if (transactionId != null) {
            completeTransactionAsync(transactionId, netstatRequest, netstatResponse, allTags.distinct(), tlsVersion, cipherSuite, httpProtocol, certificateChain, timings, pinning)
        } else {
            saveTransactionAsync(netstatRequest, netstatResponse, allTags.distinct(), tlsVersion, cipherSuite, httpProtocol, certificateChain, timings, pinning)
        }

        // Rebuild response so the app can still read the body
        val newBody = (responseBodyBytes ?: ByteArray(0)).toResponseBody(response.body.contentType())
        return response.newBuilder().body(newBody).build()
    }

    /**
     * Captures a `text/event-stream` response while the app consumes it.
     *
     * The row lands immediately with the status and headers already known, pointing at a body file
     * that grows for as long as the stream runs; every byte the app reads is copied into it and fed
     * to the SSE parser, so the events of design 3L and the joined text of 3m come from the same
     * pass. The app's response is the original source with that copy attached — nothing is buffered
     * on its behalf and nothing is replayed.
     */
    private fun captureEventStream(
        chain: Interceptor.Chain,
        response: Response,
        request: NetstatRequest,
        tags: List<String>,
        transactionId: Long?,
        durationMs: Long,
        contentType: String?,
        tlsVersion: String?,
        cipherSuite: String?,
        httpProtocol: String?,
        certificateChain: String?,
        pinning: PinningCapture?,
        timings: PhaseTimingResult?,
        capturable: Boolean,
    ): Response {
        val recorder = if (capturable) repository.newStreamRecorder(scope, config.maxBodySize) else null
        val netstatResponse = NetstatResponse(
            code = response.code,
            headers = redactHeaders(response.headers),
            bodyRef = recorder?.bodyRef,
            // Both grow as the stream runs; the recorder rewrites them on every flush.
            bodySize = 0L,
            bodyPreview = null,
            contentType = contentType,
            durationMs = durationMs,
        )
        val allTags = (tags + evaluateTagRules(request, netstatResponse)).distinct()

        scope.launch {
            // Don't crash the app for logging failures — the stream still reaches it.
            runCatching {
                val id = if (transactionId != null) {
                    repository.completeHttpTransaction(
                        transactionId, request, netstatResponse, allTags, tlsVersion, cipherSuite,
                        httpProtocol, certificateChain = certificateChain, timings = timings,
                        pinning = pinning,
                    )
                    transactionId
                } else {
                    repository.saveHttpTransaction(
                        request, netstatResponse, allTags, tlsVersion, cipherSuite, httpProtocol,
                        certificateChain = certificateChain, timings = timings, pinning = pinning,
                    )
                }
                recorder?.bind(id)
                notify(repository.getTransactionCount(), repository.getErrorCount())
            }
        }

        // A compressed event stream cannot be teed: gzip needs a source that blocks for more input,
        // and the buffer behind a live stream simply looks exhausted. Rather than block the call
        // until the server hangs up, the row is recorded without a body and the response is handed
        // over untouched — the transaction is visible, and the body screen says nothing was kept.
        if (recorder == null) return response

        val body = response.body
        val teed = object : ForwardingSource(body.source()) {
            /** Holds the slice just read long enough to copy it out; never the whole stream. */
            private val slice = Buffer()

            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = try {
                    super.read(sink, byteCount)
                } catch (e: Throwable) {
                    recorder.onEnd()
                    throw e
                }
                if (read == -1L) {
                    recorder.onEnd()
                    return -1L
                }
                // Copy, not consume: the bytes must still reach the app that asked for them.
                sink.copyTo(slice, sink.size - read, read)
                val bytes = slice.readByteArray()
                recorder.onBytes(bytes, 0, bytes.size)
                return read
            }

            override fun close() {
                // The app closing early is a normal end of stream, not a failure.
                recorder.onEnd()
                super.close()
            }
        }

        return response.newBuilder()
            .body(teed.buffer().asResponseBody(body.contentType(), body.contentLength()))
            .build()
    }

    /**
     * True when the body on the wire is compressed. A network interceptor sees it before OkHttp's
     * transparent decompression, and gzip cannot be inflated incrementally from a buffer that is
     * still growing — such a stream is passed through uncaptured rather than blocked on.
     */
    private fun isContentEncoded(response: Response): Boolean {
        val encoding = response.header("Content-Encoding") ?: return false
        return !encoding.equals("identity", ignoreCase = true)
    }

    private fun captureRequest(request: Request): NetstatRequest {
        val body = request.body
        val writeResult = body?.let {
            bodyStorage.writeStream(maxBytes = config.maxBodySize) { sink ->
                it.writeTo(sink)
            }
        }
        return NetstatRequest(
            method = request.method,
            url = request.url.toString(),
            headers = redactHeaders(request.headers),
            bodyRef = writeResult?.ref,
            bodySize = writeResult?.size ?: 0L,
            bodyPreview = writeResult?.preview,
            contentType = body?.contentType()?.toString(),
        )
    }

    private fun readResponseBody(response: Response): ByteArray? {
        val body = response.body
        val source = try {
            body.source()
        } catch (_: IllegalStateException) {
            return null
        }
        try {
            source.request(Long.MAX_VALUE)
        } catch (_: IllegalStateException) {
            return null
        }
        var buffer = source.buffer.clone()

        val encoding = response.header("Content-Encoding")
        if (encoding.equals("gzip", ignoreCase = true)) {
            GzipSource(buffer).use { gzipped ->
                val decompressed = Buffer()
                decompressed.writeAll(gzipped)
                buffer = decompressed
            }
        }

        return buffer.readByteArray()
    }

    private fun redactHeaders(headers: Headers): Map<String, List<String>> {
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

    internal fun shouldSkip(request: Request): Boolean {
        val url = request.url
        val path = url.encodedPath
        val host = url.host
        return config.skipPaths.any { it.containsMatchIn(path) } ||
            config.skipDomains.any { it.containsMatchIn(host) }
    }

    internal fun evaluateTagRules(request: NetstatRequest, response: NetstatResponse?): List<String> {
        return config.tagRules.filter { rule ->
            val pathMatch = rule.pathPattern?.containsMatchIn(request.url) ?: true
            val methodMatch = rule.method?.equals(request.method, ignoreCase = true) ?: true
            val statusMatch = rule.statusCodeRange?.let { range ->
                response?.code?.let { it in range } ?: false
            } ?: true
            val predicateMatch = rule.predicate?.invoke(request, response) ?: true
            pathMatch && methodMatch && statusMatch && predicateMatch
        }.map { it.tag }
    }

    private fun completeTransactionAsync(
        transactionId: Long,
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String?,
        cipherSuite: String?,
        httpProtocol: String?,
        certificateChain: String?,
        timings: PhaseTimingResult?,
        pinning: PinningCapture?,
    ) {
        scope.launch {
            // Don't crash the app for logging failures.
            runCatching {
                repository.completeHttpTransaction(
                    transactionId, request, response, tags, tlsVersion, cipherSuite, httpProtocol,
                    certificateChain = certificateChain, timings = timings, pinning = pinning,
                )
                notify(repository.getTransactionCount(), repository.getErrorCount())
            }
        }
    }

    private fun saveTransactionAsync(
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String?,
        cipherSuite: String?,
        httpProtocol: String?,
        certificateChain: String?,
        timings: PhaseTimingResult?,
        pinning: PinningCapture?,
    ) {
        scope.launch {
            // Don't crash the app for logging failures.
            runCatching {
                repository.saveHttpTransaction(
                    request, response, tags, tlsVersion, cipherSuite, httpProtocol,
                    certificateChain = certificateChain, timings = timings, pinning = pinning,
                )
                notify(repository.getTransactionCount(), repository.getErrorCount())
            }
        }
    }

    private fun notify(count: Int, errors: Int) {
        if (config.showNotification) notificationManager.show(count, errors)
    }
}
