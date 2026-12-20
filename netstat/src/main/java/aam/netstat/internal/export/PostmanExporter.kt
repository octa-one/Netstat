package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okio.BufferedSink
import java.util.UUID

@JsonClass(generateAdapter = true)
internal data class PostmanInfo(
    val name: String,
    val schema: String,
    @param:Json(name = "_postman_id") val postmanId: String,
)

@JsonClass(generateAdapter = true)
internal data class PostmanItem(
    val name: String,
    val request: PostmanRequest,
)

@JsonClass(generateAdapter = true)
internal data class PostmanRequest(
    val method: String,
    /** What the captured request had that this one does not. */
    val description: String? = null,
    val header: List<PostmanHeader>,
    val url: PostmanUrl,
    val body: PostmanBody? = null,
)

@JsonClass(generateAdapter = true)
internal data class PostmanHeader(val key: String, val value: String)

@JsonClass(generateAdapter = true)
internal data class PostmanUrl(
    val raw: String,
    val protocol: String,
    val host: List<String>,
    val path: List<String>,
)

@JsonClass(generateAdapter = true)
internal data class PostmanBody(val mode: String = "raw", val raw: String)

private val infoAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(PostmanInfo::class.java)
}
private val itemAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(PostmanItem::class.java)
}

/** Computed when the request is sent; a stale length would cut it or leave the server waiting. */
private val COMPUTED_HEADERS = setOf("content-length", "transfer-encoding", "connection", "host")

internal object PostmanExporter : Exporter() {

    override fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?) = object : ExportDocument {
        private val json = prettyJson(sink)

        init {
            json.beginObject().name("info")
            infoAdapter.toJson(
                json,
                PostmanInfo(
                    name = "Netstat Export",
                    schema = "https://schema.getpostman.com/json/collection/v2.1.0/collection.json",
                    postmanId = UUID.randomUUID().toString(),
                ),
            )
            json.name("item").beginArray()
        }

        override fun add(detail: TransactionDetail) {
            if (detail.transaction.type != EntryType.HTTP) return
            itemAdapter.toJson(json, buildItem(detail.request ?: return, bodyResolver))
        }

        override fun finish() {
            json.endArray().endObject()
            json.flush()
        }
    }

    private fun buildItem(req: HttpRequestEntity, bodyResolver: (String) -> ByteArray?): PostmanItem {
        val headers = HeaderParser.parseFlat(req.headers).filter { it.first.lowercase() !in COMPUTED_HEADERS }.map { (name, value) ->
            PostmanHeader(key = name, value = value)
        }
        val bytes = req.bodyRef?.let(bodyResolver)
        val text = bytes?.let { decodeText(it, req.contentType, req.truncated) }
        val note = listOfNotNull(
            req.missingBodyNote(),
            if (bytes != null && text == null) "The body is binary (${bytes.size} bytes) and is left out." else null,
            if (bytes != null && req.truncated) cutBodyNote(bytes.size.toLong(), req.fullSize) else null,
        ).joinToString(" ")
        return PostmanItem(
            name = "${req.method} ${req.path}",
            request = PostmanRequest(
                method = req.method,
                description = note.ifEmpty { null },
                header = headers,
                url = PostmanUrl(
                    raw = req.url,
                    protocol = req.scheme,
                    host = listOf(req.host),
                    path = req.path.split("/").filter { it.isNotEmpty() },
                ),
                body = text?.let { PostmanBody(raw = it) },
            ),
        )
    }
}
