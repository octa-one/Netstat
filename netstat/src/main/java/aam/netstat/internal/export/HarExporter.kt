package aam.netstat.internal.export

import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okio.BufferedSink
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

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
    val comment: String? = null,
    /** Chrome's extension: "websocket" on a socket's entry, which is how DevTools recognises one. */
    @Json(name = "_resourceType") val resourceType: String? = null,
    /** Chrome's extension carrying a socket's frames; DevTools shows them on the Messages tab. */
    @Json(name = "_webSocketMessages") val webSocketMessages: List<HarWebSocketMessage>? = null,
)

/**
 * One frame as Chrome writes it: [time] in epoch seconds, [opcode] 1 for text and 2 for binary,
 * binary [data] in base64. Only data frames — Chrome records no control frames.
 */
@JsonClass(generateAdapter = true)
internal data class HarWebSocketMessage(
    /** "send" or "receive". */
    val type: String,
    val time: Double,
    val opcode: Int,
    val data: String,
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
internal data class HarPostData(val mimeType: String, val text: String, val comment: String? = null)

@JsonClass(generateAdapter = true)
internal data class HarContent(
    val size: Long,
    val mimeType: String,
    val text: String? = null,
    /** "base64" when [text] is that and not the body itself. */
    val encoding: String? = null,
    val comment: String? = null,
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

private val entryAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(HarEntry::class.java)
}
private val creatorAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(HarCreator::class.java)
}

internal object HarExporter : Exporter() {

    private val isoFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    override fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?) = object : ExportDocument {
        private val json = prettyJson(sink)

        init {
            json.beginObject().name("log").beginObject().name("version").value("1.2").name("creator")
            creatorAdapter.toJson(json, HarCreator(name = "Netstat", version = "1.0"))
            json.name("entries").beginArray()
        }

        override fun add(detail: TransactionDetail) {
            if (detail.request == null || (detail.transaction.type != EntryType.HTTP && !detail.isWebSocket)) return
            entryAdapter.toJson(json, entry(detail, detail.request, bodyResolver))
        }

        override fun finish() {
            json.endArray().endObject().endObject()
            json.flush()
        }
    }

    private fun entry(
        detail: TransactionDetail,
        req: HttpRequestEntity,
        bodyResolver: (String) -> ByteArray?,
    ): HarEntry {
        val socket = detail.isWebSocket
        return HarEntry(
            startedDateTime = isoFormat.format(Instant.ofEpochMilli(detail.transaction.timestamp)),
            // A socket's time is its life, as DevTools shows it; a request's is its duration.
            time = if (socket) {
                (detail.transaction.closedAt ?: detail.messages.lastOrNull()?.timestamp)
                    ?.let { it - detail.transaction.timestamp } ?: 0
            } else {
                detail.response?.durationMs ?: 0
            },
            request = buildRequest(req, bodyResolver),
            response = buildResponse(detail.response, bodyResolver),
            timings = HarTimings(wait = detail.response?.durationMs ?: -1),
            comment = MOCKED_NOTE.takeIf { detail.transaction.mocked },
            resourceType = if (socket) "websocket" else null,
            webSocketMessages = if (socket) detail.messages.mapNotNull { it.toHarMessage(bodyResolver) } else null,
        )
    }

    private fun buildRequest(req: HttpRequestEntity, bodyResolver: (String) -> ByteArray?): HarRequest {
        val body = req.bodyRef?.let(bodyResolver)?.let { exportBody(it, req.contentType, req.truncated) }
        val postData = if (body != null || req.bodyOmitted != null) {
            HarPostData(
                mimeType = req.contentType ?: "application/octet-stream",
                text = body?.text ?: body?.base64.orEmpty(),
                // HAR gives a request's body no `encoding`, only a comment to say it in.
                comment = listOfNotNull(
                    "base64".takeIf { body?.base64 != null },
                    if (req.truncated) cutBodyNote(req.size, req.fullSize) else null,
                    req.missingBodyNote(),
                ).joinToString(". ").ifEmpty { null },
            )
        } else null
        return HarRequest(
            method = req.method,
            url = req.url,
            headers = headersToHar(req.headers),
            bodySize = req.fullSize ?: req.size,
            postData = postData,
        )
    }

    private fun buildResponse(resp: HttpResponseEntity?, bodyResolver: (String) -> ByteArray?): HarResponse {
        val body = resp?.bodyRef?.let(bodyResolver)?.let { exportBody(it, resp.contentType, resp.truncated) }
        return HarResponse(
            status = resp?.statusCode ?: 0,
            headers = headersToHar(resp?.headers),
            bodySize = resp?.fullSize ?: resp?.size ?: 0,
            content = HarContent(
                size = resp?.fullSize ?: resp?.size ?: 0,
                mimeType = resp?.contentType ?: "application/octet-stream",
                text = body?.text ?: body?.base64,
                encoding = "base64".takeIf { body?.base64 != null },
                comment = if (resp?.truncated == true) cutBodyNote(resp.size, resp.fullSize) else null,
            ),
        )
    }

    /** Null for what Chrome would not record: control frames, and binary whose bytes were not kept. */
    private fun EntryEntity.toHarMessage(bodyResolver: (String) -> ByteArray?): HarWebSocketMessage? {
        val opcode = when (subtype) {
            "text" -> 1
            "binary" -> 2
            else -> return null
        }
        // A text frame whose file is gone goes out as its preview: HAR cannot mark it cut, and the
        // start of a frame says more than a gap in the sequence would.
        val payload = payload(bodyResolver)
        return HarWebSocketMessage(
            type = if (status == "sent") "send" else "receive",
            time = timestamp / 1000.0,
            opcode = opcode,
            data = payload.text ?: payload.base64 ?: return null,
        )
    }

    private val TransactionDetail.isWebSocket: Boolean
        get() = transaction.type == EntryType.CONNECTION && transaction.protocol == ConnectionProtocol.WEBSOCKET

    private fun headersToHar(headersJson: String?): List<HarHeader> {
        return HeaderParser.parseFlat(headersJson).map { (name, value) -> HarHeader(name, value) }
    }
}
