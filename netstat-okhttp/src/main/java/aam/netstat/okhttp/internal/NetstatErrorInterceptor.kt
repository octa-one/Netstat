package aam.netstat.okhttp.internal

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.data.PhaseTimingResult
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.notification.NetstatNotificationManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSource
import java.io.IOException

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

    override fun intercept(chain: Interceptor.Chain): Response {
        if (NetstatRuntime.isPaused) return chain.proceed(chain.request())

        val request = chain.request()

        if (networkInterceptor.shouldSkip(request)) return chain.proceed(request)

        // Capture request and tags on the caller's thread (ThreadLocal)
        val callerTags = NetstatRuntime.currentTags()
        val netstatRequest = captureRequest(request)

        // Save in-progress transaction before the network call
        val transactionId = try {
            runBlocking { repository.saveInProgressTransaction(netstatRequest) }
        } catch (_: Exception) {
            // If DB write fails, fall back to original behavior (no in-progress tracking)
            return proceedWithoutTracking(chain, request, callerTags)
        }

        // Attach transactionId, caller tags, and the already-captured request (so the network
        // interceptor doesn't re-read and re-persist the body).
        val taggedRequest = request.newBuilder()
            .tag(NetstatTags::class.java, NetstatTags(callerTags))
            .tag(NetstatTransactionId::class.java, NetstatTransactionId(transactionId))
            .tag(NetstatCapturedRequest::class.java, NetstatCapturedRequest(netstatRequest))
            .build()

        val startMs = SystemClock.elapsedRealtime()
        val response: Response
        try {
            response = chain.proceed(taggedRequest)
        } catch (e: IOException) {
            val durationMs = SystemClock.elapsedRealtime() - startMs
            val timings = CallTimingRegistry.peek(chain.call())
            completeWithError(transactionId, netstatRequest, durationMs, e, callerTags, timings)
            throw e
        }

        // If networkResponse is null, the response was served entirely from cache —
        // the network interceptor never fired, so we need to complete it here.
        if (response.networkResponse == null) {
            val durationMs = SystemClock.elapsedRealtime() - startMs
            val timings = CallTimingRegistry.peek(chain.call())
            return completeCachedResponse(transactionId, netstatRequest, response, durationMs, callerTags, timings)
        }

        // Network response — the network interceptor will complete it
        return response
    }

    private fun proceedWithoutTracking(
        chain: Interceptor.Chain,
        request: okhttp3.Request,
        callerTags: List<String>,
    ): Response {
        val taggedRequest = if (callerTags.isNotEmpty()) {
            request.newBuilder().tag(NetstatTags::class.java, NetstatTags(callerTags)).build()
        } else request
        return chain.proceed(taggedRequest)
    }

    private fun completeWithError(
        transactionId: Long,
        netstatRequest: NetstatRequest,
        durationMs: Long,
        e: IOException,
        callerTags: List<String>,
        timings: PhaseTimingResult?,
    ) {
        val tags = callerTags + networkInterceptor.evaluateTagRules(netstatRequest, null)

        scope.launch {
            try {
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
                notify(repository.getTransactionCount(), repository.getErrorCount())
            } catch (_: Exception) {
                // Don't crash the app for logging failures
            }
        }
    }

    private fun completeCachedResponse(
        transactionId: Long,
        netstatRequest: NetstatRequest,
        response: Response,
        durationMs: Long,
        callerTags: List<String>,
        timings: PhaseTimingResult?,
    ): Response {
        val responseBodyBytes = readResponseBody(response)
        val contentType = response.header("Content-Type")

        val netstatResponse = NetstatResponse(
            code = response.code,
            headers = redactHeaders(response.headers),
            bodyRef = responseBodyBytes?.let { bodyStorage.write(it) },
            bodySize = responseBodyBytes?.size?.toLong() ?: 0L,
            bodyPreview = BodyStorage.extractPreview(responseBodyBytes),
            contentType = contentType,
            durationMs = durationMs,
        )

        val tags = callerTags +
            networkInterceptor.evaluateTagRules(netstatRequest, null) +
            networkInterceptor.evaluateTagRules(netstatRequest, netstatResponse)

        scope.launch {
            try {
                repository.completeHttpTransaction(
                    transactionId, netstatRequest, netstatResponse, tags.distinct(),
                    timings = timings,
                )
                notify(repository.getTransactionCount(), repository.getErrorCount())
            } catch (_: Exception) {
                // Don't crash the app for logging failures
            }
        }

        // Rebuild response so the app can still read the body
        val newBody = (responseBodyBytes ?: ByteArray(0)).toResponseBody(response.body.contentType())
        return response.newBuilder().body(newBody).build()
    }

    private fun notify(count: Int, errors: Int) {
        if (config.showNotification) notificationManager.show(count, errors)
    }

    private fun captureRequest(request: okhttp3.Request): NetstatRequest {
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
        try { source.request(Long.MAX_VALUE) } catch (_: IllegalStateException) { return null }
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
}
