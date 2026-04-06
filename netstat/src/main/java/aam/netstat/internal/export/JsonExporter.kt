package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal object JsonExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val arr = JSONArray()
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        for (detail in transactions) {
            val obj = JSONObject()
            obj.put("id", detail.transaction.id)
            obj.put("type", detail.transaction.type)
            obj.put("timestamp", isoFormat.format(Date(detail.transaction.timestamp)))
            obj.put("status", detail.transaction.status)
            detail.transaction.errorType?.let { obj.put("errorType", it) }
            detail.transaction.errorMessage?.let { obj.put("errorMessage", it) }
            obj.put("tags", JSONArray(detail.tags))

            detail.request?.let { req ->
                val reqObj = JSONObject()
                reqObj.put("method", req.method)
                reqObj.put("url", req.url)
                reqObj.put("headers", JSONObject(req.headers))
                reqObj.put("contentType", req.contentType)
                reqObj.put("size", req.size)
                if (req.bodyRef != null) {
                    val bytes = bodyResolver(req.bodyRef)
                    if (bytes != null) {
                        reqObj.put("body", tryDecodeBody(bytes, req.contentType))
                    }
                }
                obj.put("request", reqObj)
            }

            detail.response?.let { resp ->
                val respObj = JSONObject()
                respObj.put("statusCode", resp.statusCode)
                respObj.put("headers", JSONObject(resp.headers))
                respObj.put("contentType", resp.contentType)
                respObj.put("size", resp.size)
                respObj.put("durationMs", resp.durationMs)
                resp.tlsVersion?.let { respObj.put("tlsVersion", it) }
                resp.cipherSuite?.let { respObj.put("cipherSuite", it) }
                if (resp.bodyRef != null) {
                    val bytes = bodyResolver(resp.bodyRef)
                    if (bytes != null) {
                        respObj.put("body", tryDecodeBody(bytes, resp.contentType))
                    }
                }
                obj.put("response", respObj)
            }

            arr.put(obj)
        }
        return arr.toString(2)
    }

    private fun tryDecodeBody(bytes: ByteArray, contentType: String?): String {
        val isText = contentType?.let {
            it.contains("text") || it.contains("json") || it.contains("xml") || it.contains("form")
        } ?: true
        return if (isText) String(bytes, Charsets.UTF_8)
        else "[binary, ${bytes.size} bytes]"
    }
}
