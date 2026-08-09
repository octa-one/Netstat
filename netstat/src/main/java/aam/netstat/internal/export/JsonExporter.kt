package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@JsonClass(generateAdapter = true)
internal data class JsonExportTransaction(
    val id: Long,
    val type: String,
    val timestamp: String,
    val status: String,
    val errorType: String? = null,
    val errorMessage: String? = null,
    val tags: List<String>,
    val request: JsonExportRequest? = null,
    val response: JsonExportResponse? = null,
)

@JsonClass(generateAdapter = true)
internal data class JsonExportRequest(
    val method: String,
    val url: String,
    val headers: Map<String, List<String>>,
    val contentType: String? = null,
    val size: Long,
    val body: String? = null,
)

@JsonClass(generateAdapter = true)
internal data class JsonExportResponse(
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val contentType: String? = null,
    val size: Long,
    val durationMs: Long,
    val tlsVersion: String? = null,
    val cipherSuite: String? = null,
    val body: String? = null,
)

private val listAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter<List<JsonExportTransaction>>(
        Types.newParameterizedType(List::class.java, JsonExportTransaction::class.java)
    ).indent("  ")
}

private val headersAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter<Map<String, List<String>>>(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )
}

internal object JsonExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val isoFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC)
        val items = transactions.map { detail ->
            JsonExportTransaction(
                id = detail.transaction.id,
                type = detail.transaction.type,
                timestamp = isoFormat.format(Instant.ofEpochMilli(detail.transaction.timestamp)),
                status = detail.transaction.status,
                errorType = detail.transaction.errorType,
                errorMessage = detail.transaction.errorMessage,
                tags = detail.tags,
                request = detail.request?.let { req ->
                    JsonExportRequest(
                        method = req.method,
                        url = req.url,
                        headers = headersAdapter.fromJson(req.headers) ?: emptyMap(),
                        contentType = req.contentType,
                        size = req.size,
                        body = req.bodyRef?.let { ref ->
                            bodyResolver(ref)?.let { tryDecodeBody(it, req.contentType) }
                        },
                    )
                },
                response = detail.response?.let { resp ->
                    JsonExportResponse(
                        statusCode = resp.statusCode,
                        headers = headersAdapter.fromJson(resp.headers) ?: emptyMap(),
                        contentType = resp.contentType,
                        size = resp.size,
                        durationMs = resp.durationMs,
                        tlsVersion = resp.tlsVersion,
                        cipherSuite = resp.cipherSuite,
                        body = resp.bodyRef?.let { ref ->
                            bodyResolver(ref)?.let { tryDecodeBody(it, resp.contentType) }
                        },
                    )
                },
            )
        }
        return listAdapter.toJson(items)
    }

    private fun tryDecodeBody(bytes: ByteArray, contentType: String?): String {
        val isText = contentType?.let {
            it.contains("text") || it.contains("json") || it.contains("xml") || it.contains("form")
        } ?: true
        return if (isText) String(bytes, Charsets.UTF_8)
        else "[binary, ${bytes.size} bytes]"
    }
}
