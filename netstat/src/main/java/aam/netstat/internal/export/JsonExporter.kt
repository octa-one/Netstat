package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types
import okio.BufferedSink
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
    /** True when a mock rule answered, failed or delayed the call; absent otherwise. */
    val mocked: Boolean? = null,
    val tags: List<String>,
    val request: JsonExportRequest? = null,
    val response: JsonExportResponse? = null,
    /** When a connection ended. */
    val closedAt: String? = null,
    /** A connection's messages, oldest first; absent on a plain request. */
    val messages: List<JsonExportMessage>? = null,
)

@JsonClass(generateAdapter = true)
internal data class JsonExportMessage(
    val timestamp: String,
    /** "sent" or "received". */
    val direction: String,
    /** The transport's word for it: a frame's opcode. */
    val type: String? = null,
    /** What it calls itself: a graphql-ws message type. */
    val label: String? = null,
    /** What it is about: the GraphQL operation a frame belongs to. */
    val name: String? = null,
    val size: Long? = null,
    val text: String? = null,
    val base64: String? = null,
    /** [text] is only the start of the payload. */
    val truncated: Boolean? = null,
    val closeCode: Int? = null,
    val closeReason: String? = null,
)

@JsonClass(generateAdapter = true)
internal data class JsonExportRequest(
    val method: String,
    val url: String,
    val headers: Map<String, List<String>>,
    val contentType: String? = null,
    /** The size of the whole body, which [body] can fall short of: see [bodyTruncated]. */
    val size: Long,
    val body: String? = null,
    /** The body's bytes, when it is not text. */
    val bodyBase64: String? = null,
    /** Only the start of the body was kept. */
    val bodyTruncated: Boolean? = null,
    /** Why the body was not captured: "streaming", "too_large" or "failed". */
    val bodyOmitted: String? = null,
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
    val bodyBase64: String? = null,
    val bodyTruncated: Boolean? = null,
)

private val itemAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(JsonExportTransaction::class.java)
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

internal object JsonExporter : Exporter() {

    private val isoFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    override fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?) = object : ExportDocument {
        private val json = prettyJson(sink).apply { beginArray() }

        override fun add(detail: TransactionDetail) = itemAdapter.toJson(json, item(detail, bodyResolver))

        override fun finish() {
            json.endArray()
            json.flush()
        }
    }

    private fun item(detail: TransactionDetail, bodyResolver: (String) -> ByteArray?): JsonExportTransaction {
        val requestBody = detail.request?.let { req ->
            req.bodyRef?.let(bodyResolver)?.let { exportBody(it, req.contentType, req.truncated) }
        }
        val responseBody = detail.response?.let { resp ->
            resp.bodyRef?.let(bodyResolver)?.let { exportBody(it, resp.contentType, resp.truncated) }
        }
        return JsonExportTransaction(
            id = detail.transaction.id,
            // A connection exports as what it is on the wire ("websocket"), as it always has.
            type = detail.transaction.protocol ?: detail.transaction.type,
            timestamp = isoFormat.format(Instant.ofEpochMilli(detail.transaction.timestamp)),
            status = detail.transaction.status,
            errorType = detail.transaction.errorType,
            errorMessage = detail.transaction.errorMessage,
            mocked = detail.transaction.mocked.takeIf { it },
            tags = detail.tags,
            closedAt = detail.transaction.closedAt?.let { isoFormat.format(Instant.ofEpochMilli(it)) },
            messages = detail.messages.takeIf { it.isNotEmpty() }?.map { message ->
                val payload = message.payload(bodyResolver)
                JsonExportMessage(
                    timestamp = isoFormat.format(Instant.ofEpochMilli(message.timestamp)),
                    direction = message.status,
                    type = message.subtype,
                    label = message.label,
                    name = message.name,
                    size = message.size,
                    text = payload.text,
                    base64 = payload.base64,
                    truncated = payload.truncated.takeIf { it },
                    closeCode = message.closeCode,
                    closeReason = message.closeReason,
                )
            },
            request = detail.request?.let { req ->
                JsonExportRequest(
                    method = req.method,
                    url = req.url,
                    headers = headersAdapter.fromJson(req.headers) ?: emptyMap(),
                    contentType = req.contentType,
                    size = req.fullSize ?: req.size,
                    body = requestBody?.text,
                    bodyBase64 = requestBody?.base64,
                    bodyTruncated = req.truncated.takeIf { it },
                    bodyOmitted = req.bodyOmitted,
                )
            },
            response = detail.response?.let { resp ->
                JsonExportResponse(
                    statusCode = resp.statusCode,
                    headers = headersAdapter.fromJson(resp.headers) ?: emptyMap(),
                    contentType = resp.contentType,
                    size = resp.fullSize ?: resp.size,
                    durationMs = resp.durationMs,
                    tlsVersion = resp.tlsVersion,
                    cipherSuite = resp.cipherSuite,
                    body = responseBody?.text,
                    bodyBase64 = responseBody?.base64,
                    bodyTruncated = resp.truncated.takeIf { it },
                )
            },
        )
    }
}
