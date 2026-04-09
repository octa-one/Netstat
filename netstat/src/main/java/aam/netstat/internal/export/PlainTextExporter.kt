package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal object PlainTextExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        return transactions.joinToString("\n\n${"=".repeat(60)}\n\n") { detail ->
            exportSingle(detail, bodyResolver)
        }
    }

    private fun exportSingle(
        detail: TransactionDetail,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        val req = detail.request
        val resp = detail.response
        val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault())

        val sb = StringBuilder()
        sb.appendLine("=== ${req?.method ?: "?"} ${req?.url ?: "?"} ===")
        sb.appendLine("Status: ${resp?.statusCode ?: detail.transaction.status}")
        sb.appendLine("Duration: ${resp?.durationMs ?: 0}ms")
        sb.appendLine("Timestamp: ${dateFormat.format(Instant.ofEpochMilli(detail.transaction.timestamp))}")
        if (detail.tags.isNotEmpty()) {
            sb.appendLine("Tags: ${detail.tags.joinToString(", ")}")
        }
        if (detail.transaction.errorType != null) {
            sb.appendLine("Error: ${detail.transaction.errorType} - ${detail.transaction.errorMessage}")
        }

        sb.appendLine()
        sb.appendLine("--- Request Headers ---")
        HeaderParser.parseFlat(req?.headers).forEach { (name, value) ->
            sb.appendLine("$name: $value")
        }

        if (req?.bodyRef != null) {
            val bytes = bodyResolver(req.bodyRef)
            if (bytes != null) {
                sb.appendLine()
                sb.appendLine("--- Request Body ---")
                sb.appendLine(tryDecodeBody(bytes, req.contentType))
            }
        }

        sb.appendLine()
        sb.appendLine("--- Response Headers ---")
        HeaderParser.parseFlat(resp?.headers).forEach { (name, value) ->
            sb.appendLine("$name: $value")
        }

        if (resp?.bodyRef != null) {
            val bytes = bodyResolver(resp.bodyRef)
            if (bytes != null) {
                sb.appendLine()
                sb.appendLine("--- Response Body ---")
                sb.appendLine(tryDecodeBody(bytes, resp.contentType))
            }
        }

        return sb.toString()
    }

    private fun tryDecodeBody(bytes: ByteArray, contentType: String?): String {
        val isText = contentType?.let {
            it.contains("text") || it.contains("json") || it.contains("xml") || it.contains("form")
        } ?: true
        return if (isText) String(bytes, Charsets.UTF_8)
        else "[binary, ${bytes.size} bytes]"
    }
}
