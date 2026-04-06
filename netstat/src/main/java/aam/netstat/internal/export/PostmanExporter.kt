package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal object PostmanExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val collection = JSONObject()
        val info = JSONObject()
        info.put("name", "Netstat Export")
        info.put("schema", "https://schema.getpostman.com/json/collection/v2.1.0/collection.json")
        info.put("_postman_id", UUID.randomUUID().toString())
        collection.put("info", info)

        val items = JSONArray()
        for (detail in transactions) {
            if (detail.transaction.type != "http") continue
            val req = detail.request ?: continue
            items.put(buildItem(detail, req, bodyResolver))
        }
        collection.put("item", items)
        return collection.toString(2)
    }

    private fun buildItem(
        detail: TransactionDetail,
        req: aam.netstat.internal.data.db.HttpRequestEntity,
        bodyResolver: (String) -> ByteArray?,
    ): JSONObject {
        val item = JSONObject()
        item.put("name", "${req.method} ${req.path}")

        val request = JSONObject()
        request.put("method", req.method)

        val headers = JSONArray()
        HeaderParser.parseFlat(req.headers).forEach { (name, value) ->
            headers.put(JSONObject().put("key", name).put("value", value))
        }
        request.put("header", headers)

        val url = JSONObject()
        url.put("raw", req.url)
        url.put("protocol", req.scheme)
        url.put("host", JSONArray().put(req.host))
        url.put("path", JSONArray(req.path.split("/").filter { it.isNotEmpty() }))
        request.put("url", url)

        if (req.bodyRef != null) {
            val bytes = bodyResolver(req.bodyRef)
            if (bytes != null) {
                val body = JSONObject()
                body.put("mode", "raw")
                body.put("raw", String(bytes, Charsets.UTF_8))
                request.put("body", body)
            }
        }

        item.put("request", request)
        return item
    }
}
