package aam.netstat.internal.export

import aam.netstat.internal.NetstatJson
import aam.netstat.internal.data.db.TransactionDetail
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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

private val listAdapter = NetstatJson.moshi.adapter<List<JsonExportTransaction>>(
    Types.newParameterizedType(List::class.java, JsonExportTransaction::class.java)
).indent("  ")

internal object JsonExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val items = transactions.map { detail ->
            JsonExportTransaction(
                id = detail.transaction.id,
                type = detail.transaction.type,
                timestamp = isoFormat.format(Date(detail.transaction.timestamp)),
                status = detail.transaction.status,
                errorType = detail.transaction.errorType,
                errorMessage = detail.transaction.errorMessage,
                tags = detail.tags,
                request = detail.request?.let { req ->
                    JsonExportRequest(
                        method = req.method,
                        url = req.url,
                        headers = NetstatJson.headersAdapter.fromJson(req.headers) ?: emptyMap(),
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
                        headers = NetstatJson.headersAdapter.fromJson(resp.headers) ?: emptyMap(),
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
