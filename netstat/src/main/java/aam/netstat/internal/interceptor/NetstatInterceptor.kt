package aam.netstat.internal.interceptor

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.TransactionRepository
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSource
import java.io.IOException
import java.nio.charset.Charset

internal class NetstatInterceptor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
    private val notificationCallback: (suspend (Long, Int) -> Unit)? = null,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        if (Netstat.isPaused) return chain.proceed(chain.request())

        val request = chain.request()

        if (shouldSkip(request)) return chain.proceed(request)

        val netstatRequest = captureRequest(request)
        val tags = Netstat.getCurrentTags() + evaluateTagRules(netstatRequest, null)

        val startMs = SystemClock.elapsedRealtime()
        val response: Response
        try {
            response = chain.proceed(request)
        } catch (e: IOException) {
            saveTransactionAsync(netstatRequest, null, tags, 0L, null, null)
            throw e
        }

        val durationMs = SystemClock.elapsedRealtime() - startMs

        // Extract TLS info if available
        val tlsVersion = chain.connection()?.protocol()?.toString()
        val cipherSuite = chain.connection()?.handshake()?.cipherSuite?.javaName

        val responseBodyBytes = readResponseBody(response)
        val contentType = response.header("Content-Type")

        val netstatResponse = NetstatResponse(
            code = response.code,
            headers = redactHeaders(response.headers),
            body = responseBodyBytes,
            contentType = contentType,
            durationMs = durationMs,
        )

        val allTags = tags + evaluateTagRules(netstatRequest, netstatResponse) - tags.toSet()
        saveTransactionAsync(netstatRequest, netstatResponse, allTags.distinct(), durationMs, tlsVersion, cipherSuite)

        // Rebuild response so the app can still read the body
        val newBody = (responseBodyBytes ?: ByteArray(0)).toResponseBody(response.body?.contentType())
        return response.newBuilder().body(newBody).build()
    }

    private fun captureRequest(request: Request): NetstatRequest {
        val bodyBytes = request.body?.let { body ->
            if (body.contentLength() > config.maxBodySize) {
                val buffer = Buffer()
                body.writeTo(buffer)
                buffer.readByteArray(config.maxBodySize)
            } else {
                val buffer = Buffer()
                body.writeTo(buffer)
                buffer.readByteArray()
            }
        }
        return NetstatRequest(
            method = request.method,
            url = request.url.toString(),
            headers = redactHeaders(request.headers),
            body = bodyBytes,
            contentType = request.body?.contentType()?.toString(),
        )
    }

    private fun readResponseBody(response: Response): ByteArray? {
        val body = response.body ?: return null
        val source = body.source()
        source.request(Long.MAX_VALUE)
        var buffer = source.buffer.clone()

        val encoding = response.header("Content-Encoding")
        if (encoding.equals("gzip", ignoreCase = true)) {
            GzipSource(buffer).use { gzipped ->
                val decompressed = Buffer()
                decompressed.writeAll(gzipped)
                buffer = decompressed
            }
        }

        val size = buffer.size
        return if (size > config.maxBodySize) {
            buffer.readByteArray(config.maxBodySize)
        } else {
            buffer.readByteArray()
        }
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

    private fun shouldSkip(request: Request): Boolean {
        val url = request.url
        val path = url.encodedPath
        val host = url.host
        return config.skipPaths.any { it.containsMatchIn(path) } ||
            config.skipDomains.any { it.containsMatchIn(host) }
    }

    private fun evaluateTagRules(request: NetstatRequest, response: NetstatResponse?): List<String> {
        return config.tagRules.filter { rule ->
            val pathMatch = rule.pathPattern?.let { it.containsMatchIn(request.url) } ?: true
            val methodMatch = rule.method?.let { it.equals(request.method, ignoreCase = true) } ?: true
            val statusMatch = rule.statusCodeRange?.let { range ->
                response?.code?.let { it in range } ?: false
            } ?: true
            val predicateMatch = rule.predicate?.invoke(request, response) ?: true
            pathMatch && methodMatch && statusMatch && predicateMatch
        }.map { it.tag }
    }

    private fun saveTransactionAsync(
        request: NetstatRequest,
        response: NetstatResponse?,
        tags: List<String>,
        durationMs: Long,
        tlsVersion: String?,
        cipherSuite: String?,
    ) {
        scope.launch {
            try {
                val resp = response ?: NetstatResponse(
                    code = 0,
                    headers = emptyMap(),
                    body = null,
                    contentType = null,
                    durationMs = durationMs,
                )
                val statusCode = resp.code
                repository.saveHttpTransaction(request, resp, tags, tlsVersion, cipherSuite)
                notificationCallback?.invoke(
                    repository.getTransactionCount().toLong(),
                    repository.getErrorCount(),
                )
            } catch (e: Exception) {
                // Don't crash the app for logging failures
            }
        }
    }
}
