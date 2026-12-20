package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.ui.common.formatSize
import okio.BufferedSink

/**
 * Commands that can be run again. What was captured is what went over the wire, and some of it must
 * not be repeated literally: curl works out the framing headers itself, and a copied
 * `Accept-Encoding: gzip` makes it print compressed bytes. What a command cannot reproduce — a body
 * that was cut, or is not text — is said in a comment above it rather than sent wrong.
 */
internal object CurlExporter : Exporter() {

    /** Set by curl from the command itself: a captured value is wrong as soon as anything is edited. */
    private val OWNED_BY_CURL =
        setOf("host", "content-length", "transfer-encoding", "connection", "accept-encoding")

    override fun open(sink: BufferedSink, bodyResolver: (String) -> ByteArray?) = object : ExportDocument {
        private var first = true

        override fun add(detail: TransactionDetail) {
            if (detail.transaction.type != EntryType.HTTP) return
            val command = exportSingle(detail, bodyResolver) ?: return
            if (!first) sink.writeUtf8("\n\n")
            first = false
            sink.writeUtf8(command)
        }

        override fun finish() = Unit
    }

    fun exportSingle(
        detail: TransactionDetail,
        bodyResolver: (String) -> ByteArray?,
    ): String? {
        val req = detail.request ?: return null
        val notes = mutableListOf<String>()
        val body = bodyText(req, bodyResolver, notes)
        val headers = HeaderParser.parseFlat(req.headers)

        val command = StringBuilder("curl")
        when {
            // -X HEAD makes curl wait for a body that never comes.
            req.method == "HEAD" -> command.append(" --head")
            req.method != "GET" || body != null -> command.append(" -X ${req.method}")
        }
        // Else curl reads [] and {} in a URL as a pattern of several URLs.
        if (req.url.any { it in "[]{}" }) command.append(" --globoff")
        if (headers.any { (name, value) -> name.equals("Accept-Encoding", true) && "gzip" in value }) {
            command.append(" --compressed")
        }

        headers.filter { (name, _) -> name.lowercase() !in OWNED_BY_CURL }.forEach { (name, value) ->
            // "Name:" tells curl to leave the header out; "Name;" is how it sends an empty one.
            val header = if (value.isEmpty()) "$name;" else "$name: $value"
            command.append(" \\\n  -H ${quoted(header)}")
        }
        if (body != null) {
            // Without this curl calls any data a form.
            if (headers.none { it.first.equals("Content-Type", true) }) command.append(" \\\n  -H 'Content-Type:'")
            // --data-raw, not -d: a body that starts with @ is a body, not a file name.
            command.append(" \\\n  --data-raw ${quoted(body)}")
        }
        command.append(" \\\n  ${quoted(req.url)}")
        return notes.joinToString("") { "# $it\n" } + command
    }

    private fun bodyText(
        req: HttpRequestEntity,
        bodyResolver: (String) -> ByteArray?,
        notes: MutableList<String>,
    ): String? {
        req.missingBodyNote()?.let { notes += it }
        val bytes = req.bodyRef?.let(bodyResolver) ?: return null
        if (req.truncated) notes += cutBodyNote(bytes.size.toLong(), req.fullSize)
        val text = decodeText(bytes, req.contentType, req.truncated)
        if (text == null) notes += "The body is binary (${formatSize(bytes.size.toLong())}) and is left out."
        return text
    }

    private fun quoted(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
