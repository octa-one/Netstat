package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import android.util.Base64
import com.squareup.moshi.JsonClass
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@JsonClass(generateAdapter = true)
internal data class HarRoot(val log: HarLog)

@JsonClass(generateAdapter = true)
internal data class HarLog(
    val version: String = "1.2",
    val creator: HarCreator,
    val entries: List<HarEntry>,
)

@JsonClass(generateAdapter = true)
internal data class HarCreator(val name: String, val version: String)

@JsonClass(generateAdapter = true)
internal data class HarEntry(
    val startedDateTime: String,
    val time: Long,
    val request: HarRequest,
    val response: HarResponse,
    val cache: Map<String, String> = emptyMap(),
    val timings: HarTimings,
)

@JsonClass(generateAdapter = true)
internal data class HarRequest(
    val method: String,
    val url: String,
    val httpVersion: String = "HTTP/1.1",
    val headers: List<HarHeader>,
    val queryString: List<String> = emptyList(),
    val headersSize: Int = -1,
    val bodySize: Long,
    val postData: HarPostData? = null,
)

@JsonClass(generateAdapter = true)
internal data class HarResponse(
    val status: Int,
    val statusText: String = "",
    val httpVersion: String = "HTTP/1.1",
    val headers: List<HarHeader>,
    val headersSize: Int = -1,
    val bodySize: Long,
    val content: HarContent,
    val redirectURL: String = "",
)

@JsonClass(generateAdapter = true)
internal data class HarHeader(val name: String, val value: String)

@JsonClass(generateAdapter = true)
internal data class HarPostData(val mimeType: String, val text: String)

@JsonClass(generateAdapter = true)
internal data class HarContent(
    val size: Long,
    val mimeType: String,
    val text: String? = null,
)

@JsonClass(generateAdapter = true)
internal data class HarTimings(
    val send: Long = -1,
    val wait: Long = -1,
    val receive: Long = -1,
    val dns: Long = -1,
    val connect: Long = -1,
    val ssl: Long = -1,
)

private val harAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(HarRoot::class.java).indent("  ")
}

internal object HarExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val isoFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC)
        val entries = transactions
            .filter { it.transaction.type == EntryType.HTTP && it.request != null }
            .map { detail ->
                val req = detail.request!!
                HarEntry(
                    startedDateTime = isoFormat.format(Instant.ofEpochMilli(detail.transaction.timestamp)),
                    time = detail.response?.durationMs ?: 0,
                    request = buildRequest(req, bodyResolver),
                    response = buildResponse(detail.response, bodyResolver),
                    timings = HarTimings(wait = detail.response?.durationMs ?: -1),
                )
            }
        val har = HarRoot(
            log = HarLog(
                creator = HarCreator(name = "Netstat", version = "1.0"),
                entries = entries,
            )
        )
        return harAdapter.toJson(har)
    }

    private fun buildRequest(req: HttpRequestEntity, bodyResolver: (String) -> ByteArray?): HarRequest {
        val postData = req.bodyRef?.let { ref ->
            bodyResolver(ref)?.let { bytes ->
                HarPostData(
                    mimeType = req.contentType ?: "application/octet-stream",
                    text = tryDecodeText(bytes, req.contentType),
                )
            }
        }
        return HarRequest(
            method = req.method,
            url = req.url,
            headers = headersToHar(req.headers),
            bodySize = req.size,
            postData = postData,
        )
    }

    private fun buildResponse(resp: HttpResponseEntity?, bodyResolver: (String) -> ByteArray?): HarResponse {
        val bodyText = resp?.bodyRef?.let { ref ->
            bodyResolver(ref)?.let { tryDecodeText(it, resp.contentType) }
        }
        return HarResponse(
            status = resp?.statusCode ?: 0,
            headers = headersToHar(resp?.headers),
            bodySize = resp?.size ?: 0,
            content = HarContent(
                size = resp?.size ?: 0,
                mimeType = resp?.contentType ?: "application/octet-stream",
                text = bodyText,
            ),
        )
    }

    private fun headersToHar(headersJson: String?): List<HarHeader> {
        return HeaderParser.parseFlat(headersJson).map { (name, value) -> HarHeader(name, value) }
    }

    private fun tryDecodeText(bytes: ByteArray, contentType: String?): String {
        val isText = contentType?.let {
            it.contains("text") || it.contains("json") || it.contains("xml") ||
                it.contains("html") || it.contains("form")
        } ?: false
        return if (isText) String(bytes, Charsets.UTF_8)
        else Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
