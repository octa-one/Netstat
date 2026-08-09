package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.UUID

@JsonClass(generateAdapter = true)
internal data class PostmanCollection(
    val info: PostmanInfo,
    val item: List<PostmanItem>,
)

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

private val collectionAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(PostmanCollection::class.java).indent("  ")
}

internal object PostmanExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val items = transactions
            .filter { it.transaction.type == EntryType.HTTP && it.request != null }
            .map { detail -> buildItem(detail.request!!, bodyResolver) }

        val collection = PostmanCollection(
            info = PostmanInfo(
                name = "Netstat Export",
                schema = "https://schema.getpostman.com/json/collection/v2.1.0/collection.json",
                postmanId = UUID.randomUUID().toString(),
            ),
            item = items,
        )
        return collectionAdapter.toJson(collection)
    }

    private fun buildItem(req: HttpRequestEntity, bodyResolver: (String) -> ByteArray?): PostmanItem {
        val headers = HeaderParser.parseFlat(req.headers).map { (name, value) ->
            PostmanHeader(key = name, value = value)
        }
        val body = req.bodyRef?.let { ref ->
            bodyResolver(ref)?.let { bytes ->
                PostmanBody(raw = String(bytes, Charsets.UTF_8))
            }
        }
        return PostmanItem(
            name = "${req.method} ${req.path}",
            request = PostmanRequest(
                method = req.method,
                header = headers,
                url = PostmanUrl(
                    raw = req.url,
                    protocol = req.scheme,
                    host = listOf(req.host),
                    path = req.path.split("/").filter { it.isNotEmpty() },
                ),
                body = body,
            ),
        )
    }
}
