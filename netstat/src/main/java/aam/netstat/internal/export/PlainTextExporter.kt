package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import okio.BufferedSink
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal object PlainTextExporter : Exporter() {

    override fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?) = object : ExportDocument {
        private var first = true

        override fun add(detail: TransactionDetail) {
            if (!first) sink.writeUtf8("\n\n${"=".repeat(60)}\n\n")
            first = false
            sink.writeUtf8(exportSingle(detail, bodyResolver))
        }

        override fun finish() = Unit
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
        if (detail.transaction.mocked) sb.appendLine(MOCKED_NOTE)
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
                sb.appendLine(bodyText(bytes, req.contentType, req.truncated))
                if (req.truncated) sb.appendLine("[${cutBodyNote(bytes.size.toLong(), req.fullSize)}]")
            }
        }
        req?.missingBodyNote()?.let {
            sb.appendLine()
            sb.appendLine("--- Request Body ---")
            sb.appendLine("[$it]")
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
                sb.appendLine(bodyText(bytes, resp.contentType, resp.truncated))
                if (resp.truncated) sb.appendLine("[${cutBodyNote(bytes.size.toLong(), resp.fullSize)}]")
            }
        }

        // A connection's traffic is its messages.
        if (detail.messages.isNotEmpty()) {
            val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
            sb.appendLine()
            sb.appendLine("--- Messages (${detail.messages.size}) ---")
            detail.messages.forEach { message ->
                val arrow = if (message.status == "sent") "->" else "<-"
                val kind = listOfNotNull(message.subtype, message.label?.takeIf { it != message.subtype })
                    .joinToString(" ")
                val payload = message.payload(bodyResolver)
                val body = when {
                    message.closeCode != null -> "${message.closeCode} ${message.closeReason.orEmpty()}".trim()
                    payload.text != null -> payload.text + if (payload.truncated) " […]" else ""
                    payload.base64 != null -> "[binary, ${message.size ?: 0} bytes] ${payload.base64}"
                    else -> "[binary, ${message.size ?: 0} bytes, not kept]"
                }
                sb.appendLine("${timeFormat.format(Instant.ofEpochMilli(message.timestamp))} $arrow $kind  $body")
            }
        }

        return sb.toString()
    }

    private fun bodyText(bytes: ByteArray, contentType: String?, truncated: Boolean): String =
        decodeText(bytes, contentType, truncated) ?: "[binary, ${bytes.size} bytes]"
}
