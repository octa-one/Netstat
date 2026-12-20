package aam.netstat.okhttp.internal

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.data.PhaseTimingResult
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.notification.NetstatNotificationManager
import aam.netstat.internal.util.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Application-level interceptor that captures requests the network interceptor cannot see:
 * - Connection failures (IOException) — network interceptor never fires
 * - Cached responses (networkResponse == null) — served from OkHttp cache, skips network layer
 *
 * Successful network responses pass through here untouched — [NetstatInterceptor] handles those
 * as a network interceptor with access to TLS/certificate info via chain.connection().
 */
internal class NetstatErrorInterceptor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val networkInterceptor: NetstatInterceptor,
    private val scope: CoroutineScope,
    private val notificationManager: NetstatNotificationManager,
    private val bodyStorage: BodyStorage,
) : Interceptor {

    private val requestCapture = RequestCapture(config, bodyStorage)

    override fun intercept(chain: Interceptor.Chain): Response = try {
        capture(chain)
    } finally {
        // Everyone who needs the listener past this point holds it. The call's own end is no signal
        // to rely on: a body the app never closes never ends its call.
        CallTimingRegistry.remove(chain.call())
    }

    private fun capture(chain: Interceptor.Chain): Response {
        if (NetstatRuntime.isPaused) return chain.proceed(chain.request())

        val request = chain.request()

        if (networkInterceptor.shouldSkip(request)) return chain.proceed(request)

        val startNanos = System.nanoTime()
        // An enqueued call runs this on a dispatcher thread, where the caller's thread-local tags
        // are not; the listener read them when the call started, on the thread that started it.
        val callerTags = (CallTimingRegistry.get(chain.call())?.callerTags.orEmpty() +
            NetstatRuntime.currentTags()).distinct()
        val netstatRequest = requestCapture.capture(request)

        // Save in-progress transaction before the network call
        val transactionId = runCatching {
            runBlocking { repository.saveInProgressTransaction(netstatRequest) }
        }.getOrElse {
            if (it is InterruptedException) Thread.currentThread().interrupt()
            // If DB write fails, fall back to original behavior (no in-progress tracking)
            return proceedWithoutTracking(chain, request, netstatRequest, callerTags)
        }

        // Attach transactionId, caller tags, and the already-captured request (so the network
        // interceptor doesn't re-read and re-persist the body).
        val taggedRequest = request.newBuilder()
            .tag(NetstatTags::class.java, NetstatTags(callerTags))
            .tag(NetstatTransactionId::class.java, NetstatTransactionId(transactionId, startNanos))
            .tag(NetstatCapturedRequest::class.java, NetstatCapturedRequest(netstatRequest))
            .build()

        val response: Response
        try {
            response = chain.proceed(taggedRequest)
        } catch (e: Throwable) {
            // Not only IOException: an interceptor of the app's that throws ends the call too.
            val durationMs = (System.nanoTime() - startNanos) / 1_000_000L
            val timings = CallTimingRegistry.peek(chain.call())
            completeWithError(transactionId, netstatRequest, durationMs, e, callerTags, timings)
            throw e
        }

        // If networkResponse is null, the response was served entirely from cache —
        // the network interceptor never fired, so we need to complete it here.
        if (response.networkResponse == null) {
            val listener = CallTimingRegistry.get(chain.call())
            return completeCachedResponse(transactionId, netstatRequest, response, startNanos, callerTags, listener)
        }

        // Network response — the network interceptor will complete it
        return response
    }

    private fun proceedWithoutTracking(
        chain: Interceptor.Chain,
        request: okhttp3.Request,
        captured: NetstatRequest,
        callerTags: List<String>,
    ): Response = chain.proceed(
        request.newBuilder()
            .tag(NetstatTags::class.java, NetstatTags(callerTags))
            // So the network layer does not have the body produced a third time.
            .tag(NetstatCapturedRequest::class.java, NetstatCapturedRequest(captured))
            .build()
    )

    private fun completeWithError(
        transactionId: Long,
        netstatRequest: NetstatRequest,
        durationMs: Long,
        e: Throwable,
        callerTags: List<String>,
        timings: PhaseTimingResult?,
    ) {
        val tags = callerTags + networkInterceptor.evaluateTagRules(netstatRequest, null)

        scope.launchCaptureWrite {
            // Don't crash the app for logging failures.
            runSuspendCatching {
                val emptyResponse = NetstatResponse(
                    code = 0,
                    headers = emptyMap(),
                    durationMs = durationMs,
                )
                repository.completeHttpTransaction(
                    transactionId, netstatRequest, emptyResponse, tags,
                    errorType = e.javaClass.simpleName,
                    errorMessage = e.message,
                    timings = timings,
                )
                notificationManager.onCaptured(netstatRequest, emptyResponse, failed = true)
            }
        }
    }

    /**
     * A response served from OkHttp's cache never reaches the network layer, so it is recorded
     * here — teed like any other body, and completed when the app is done with it. At this layer
     * the transparent decompression has already happened: the bytes are the plain body.
     */
    private fun completeCachedResponse(
        transactionId: Long,
        netstatRequest: NetstatRequest,
        response: Response,
        startNanos: Long,
        callerTags: List<String>,
        listener: NetstatEventListener?,
    ): Response {
        val code = response.code
        val headers = requestCapture.redactHeaders(response.headers)
        val contentType = response.header("Content-Type")
        return ResponseBodyTee(bodyStorage, config.maxBodySize).tee(response) { body, error ->
            val durationMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
            val timings = listener?.snapshot()
            scope.launchCaptureWrite {
                // Don't crash the app for logging failures.
                runSuspendCatching {
                    val netstatResponse = NetstatResponse(
                        code = code,
                        headers = headers,
                        bodyRef = body.ref,
                        bodySize = body.size,
                        bodyPreview = body.preview,
                        contentType = contentType,
                        durationMs = durationMs,
                        bodyTruncated = body.truncated,
                        bodyFullSize = body.fullSize,
                    )
                    val tags = callerTags +
                        networkInterceptor.evaluateTagRules(netstatRequest, null) +
                        networkInterceptor.evaluateTagRules(netstatRequest, netstatResponse)
                    repository.completeHttpTransaction(
                        transactionId, netstatRequest, netstatResponse, tags.distinct(),
                        errorType = error?.javaClass?.simpleName,
                        errorMessage = error?.message,
                        timings = timings,
                        bodyClosedAt = body.closedAt(error),
                    )
                    notificationManager.onCaptured(netstatRequest, netstatResponse, failed = error != null)
                }
            }
        }
    }
}
