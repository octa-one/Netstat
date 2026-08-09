package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.TransactionDetail

internal object CurlExporter {

    fun export(
        transactions: List<TransactionDetail>,
        bodyResolver: (String) -> ByteArray?,
    ): String {
        return transactions.filter { it.transaction.type == EntryType.HTTP }
            .mapNotNull { exportSingle(it, bodyResolver) }
            .joinToString("\n\n")
    }

    fun exportSingle(
        detail: TransactionDetail,
        bodyResolver: (String) -> ByteArray?,
    ): String? {
        val req = detail.request ?: return null
        val sb = StringBuilder("curl")

        if (req.method != "GET") {
            sb.append(" -X ${req.method}")
        }

        HeaderParser.parseFlat(req.headers).forEach { (name, value) ->
            sb.append(" \\\n  -H '${shellEscape(name)}: ${shellEscape(value)}'")
        }

        if (req.bodyRef != null) {
            val bytes = bodyResolver(req.bodyRef)
            if (bytes != null) {
                val isText = req.contentType?.let {
                    it.contains("text") || it.contains("json") || it.contains("xml") || it.contains("form")
                } ?: false
                if (isText) {
                    sb.append(" \\\n  -d '${shellEscape(String(bytes, Charsets.UTF_8))}'")
                } else {
                    sb.append(" \\\n  --data-binary '(${bytes.size} bytes binary)'")
                }
            }
        }

        sb.append(" \\\n  '${req.url}'")
        return sb.toString()
    }

    private fun shellEscape(s: String): String {
        return s.replace("'", "'\\''")
    }
}
