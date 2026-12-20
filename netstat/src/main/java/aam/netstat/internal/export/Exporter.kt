package aam.netstat.internal.export

import aam.netstat.internal.data.db.TransactionDetail
import com.squareup.moshi.JsonWriter
import okio.Buffer
import okio.BufferedSink

/**
 * One export format. It writes an item at a time, so what is in memory is one transaction and its
 * bodies, not the whole capture several times over.
 */
internal abstract class Exporter {

    /** Starts a document in [sink]. The caller adds the items, finishes it, and owns the sink. */
    abstract fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?): ExportDocument

    /** The whole document as a string, for something known to be small. */
    fun export(transactions: List<TransactionDetail>, bodyResolver: (String) -> ByteArray?): String {
        val buffer = Buffer()
        val document = open(buffer, bodyResolver)
        transactions.forEach(document::add)
        document.finish()
        return buffer.readUtf8()
    }
}

internal interface ExportDocument {
    /** Writes [detail], or nothing when the format has no form for it. */
    fun add(detail: TransactionDetail)
    fun finish()
}

internal fun ExportFormat.exporter(): Exporter = when (this) {
    ExportFormat.HAR -> HarExporter
    ExportFormat.CURL -> CurlExporter
    ExportFormat.POSTMAN -> PostmanExporter
    ExportFormat.PLAIN_TEXT -> PlainTextExporter
    ExportFormat.JSON -> JsonExporter
}

internal fun prettyJson(sink: BufferedSink): JsonWriter = JsonWriter.of(sink).apply { indent = "  " }
