package aam.netstat.internal.interceptor

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.notification.NetstatNotificationManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSource
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class NetstatInterceptor @Inject constructor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val scope: CoroutineScope,
    private val notificationManager: NetstatNotificationManager,
    private val bodyStorage: BodyStorage,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        if (Netstat.isPaused) return chain.proceed(chain.request())

        val request = chain.request()

        if (shouldSkip(request)) return chain.proceed(request)

        // If the application interceptor already captured (and persisted) the request body, reuse
        // it — otherwise this would re-read the OkHttp body and write a second orphaned file.
        val netstatRequest = request.tag(NetstatCapturedRequest::class.java)?.request
            ?: captureRequest(request)
        val callerTags = request.tag(NetstatTags::class.java)?.tags ?: Netstat.getCurrentTags()
        val tags = callerTags + evaluateTagRules(netstatRequest, null)
        val transactionId = request.tag(NetstatTransactionId::class.java)?.id

        val startMs = SystemClock.elapsedRealtime()
        val response = chain.proceed(request)
        val durationMs = SystemClock.elapsedRealtime() - startMs

        // Extract TLS info — available because this runs as a network interceptor
        val tlsVersion = chain.connection()?.protocol()?.toString()
        val cipherSuite = chain.connection()?.handshake()?.cipherSuite?.javaName
        val certificateChain = try {
            chain.connection()?.handshake()?.peerCertificates?.let {
                CertificateSerializer.serialize(it)
            }
        } catch (_: Exception) { null }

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

        val allTags = tags + evaluateTagRules(netstatRequest, netstatResponse) - tags.toSet()
        if (transactionId != null) {
            completeTransactionAsync(transactionId, netstatRequest, netstatResponse, allTags.distinct(), tlsVersion, cipherSuite, certificateChain)
        } else {
            saveTransactionAsync(netstatRequest, netstatResponse, allTags.distinct(), tlsVersion, cipherSuite, certificateChain)
        }

        // Rebuild response so the app can still read the body
        val newBody = (responseBodyBytes ?: ByteArray(0)).toResponseBody(response.body.contentType())
        return response.newBuilder().body(newBody).build()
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
        certificateChain: String?,
    ) {
        scope.launch {
            try {
                repository.completeHttpTransaction(
                    transactionId, request, response, tags, tlsVersion, cipherSuite,
                    certificateChain = certificateChain,
                )
                notify(repository.getTransactionCount(), repository.getErrorCount())
            } catch (_: Exception) {
                // Don't crash the app for logging failures
            }
        }
    }

    private fun saveTransactionAsync(
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String?,
        cipherSuite: String?,
        certificateChain: String?,
    ) {
        scope.launch {
            try {
                repository.saveHttpTransaction(
                    request, response, tags, tlsVersion, cipherSuite,
                    certificateChain = certificateChain,
                )
                notify(repository.getTransactionCount(), repository.getErrorCount())
            } catch (_: Exception) {
                // Don't crash the app for logging failures
            }
        }
    }

    private fun notify(count: Int, errors: Int) {
        if (config.showNotification) notificationManager.show(count, errors)
    }
}
