package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object HarExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val har = JSONObject()
        val log = JSONObject()
        log.put("version", "1.2")
        log.put("creator", JSONObject().put("name", "Netstat").put("version", "1.0"))
        log.put("entries", buildEntries(transactions, bodyResolver))
        har.put("log", log)
        return har.toString(2)
    }

    private fun buildEntries(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): JSONArray {
        val entries = JSONArray()
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        for (detail in transactions) {
            if (detail.transaction.type != "http") continue
            val req = detail.request ?: continue
            val resp = detail.response

            val entry = JSONObject()
            entry.put("startedDateTime", isoFormat.format(Date(detail.transaction.timestamp)))
            entry.put("time", resp?.durationMs ?: 0)
            entry.put("request", buildRequest(req, bodyResolver))
            entry.put("response", buildResponse(resp, bodyResolver))
            entry.put("cache", JSONObject())
            entry.put("timings", JSONObject()
                .put("send", -1)
                .put("wait", resp?.durationMs ?: -1)
                .put("receive", -1)
                .put("dns", -1)
                .put("connect", -1)
                .put("ssl", -1))
            entries.put(entry)
        }
        return entries
    }

    private fun buildRequest(
        req: aam.netstat.internal.data.db.HttpRequestEntity,
        bodyResolver: (String) -> ByteArray?,
    ): JSONObject {
        val obj = JSONObject()
        obj.put("method", req.method)
        obj.put("url", req.url)
        obj.put("httpVersion", "HTTP/1.1")
        obj.put("headers", headersToHar(req.headers))
        obj.put("queryString", JSONArray())
        obj.put("headersSize", -1)
        obj.put("bodySize", req.size)
        if (req.bodyRef != null) {
            val bytes = bodyResolver(req.bodyRef)
            if (bytes != null) {
                val postData = JSONObject()
                postData.put("mimeType", req.contentType ?: "application/octet-stream")
                postData.put("text", tryDecodeText(bytes, req.contentType))
                obj.put("postData", postData)
            }
        }
        return obj
    }

    private fun buildResponse(
        resp: aam.netstat.internal.data.db.HttpResponseEntity?,
        bodyResolver: (String) -> ByteArray?,
    ): JSONObject {
        val obj = JSONObject()
        obj.put("status", resp?.statusCode ?: 0)
        obj.put("statusText", "")
        obj.put("httpVersion", "HTTP/1.1")
        obj.put("headers", headersToHar(resp?.headers))
        obj.put("headersSize", -1)
        obj.put("bodySize", resp?.size ?: 0)
        val content = JSONObject()
        content.put("size", resp?.size ?: 0)
        content.put("mimeType", resp?.contentType ?: "application/octet-stream")
        if (resp?.bodyRef != null) {
            val bytes = bodyResolver(resp.bodyRef)
            if (bytes != null) {
                content.put("text", tryDecodeText(bytes, resp.contentType))
            }
        }
        obj.put("content", content)
        obj.put("redirectURL", "")
        return obj
    }

    private fun headersToHar(headersJson: String?): JSONArray {
        val arr = JSONArray()
        HeaderParser.parseFlat(headersJson).forEach { (name, value) ->
            arr.put(JSONObject().put("name", name).put("value", value))
        }
        return arr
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
