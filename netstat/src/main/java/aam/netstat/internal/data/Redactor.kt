package aam.netstat.internal.data

import aam.netstat.api.NetstatConfig
import java.net.URLDecoder
import java.util.Locale

/**
 * Replaces the values `NetstatConfig.redactQueryParams` and `redactBodyFields` name with `**`.
 *
 * Everything else keeps its exact bytes. A URL is edited as text, never parsed: capture sees URLs
 * `java.net.URI` refuses. A body is scanned rather than parsed, so one cut at `maxBodySize`, or not
 * quite JSON, still loses its secrets; the scan follows strings, so a field name quoted inside a value
 * is not mistaken for a field.
 *
 * Not covered: multipart parts, binary messages, and JSON carried as an escaped string inside JSON.
 */
internal class Redactor(queryParams: Set<String>, bodyFields: Set<String>) {

    constructor(config: NetstatConfig) : this(config.redactQueryParams, config.redactBodyFields)

    private val params = queryParams.mapTo(mutableSetOf()) { it.lowercase(Locale.ROOT) }
    private val fields = bodyFields.mapTo(mutableSetOf()) { it.lowercase(Locale.ROOT) }

    val redactsBodies: Boolean get() = fields.isNotEmpty()

    fun url(url: String): String {
        if (params.isEmpty()) return url
        val start = url.indexOf('?')
        if (start < 0) return url
        val end = url.indexOf('#').let { if (it < 0) url.length else it }
        if (end < start) return url
        return url.substring(0, start + 1) + pairs(url.substring(start + 1, end), params) + url.substring(end)
    }

    /** The redacted body, or null when there is nothing in it to hide. */
    fun body(bytes: ByteArray, contentType: String?): ByteArray? {
        if (fields.isEmpty() || bytes.isEmpty()) return null
        val type = contentType.orEmpty().lowercase(Locale.ROOT)
        // One char per byte, so whatever is not replaced goes back exactly as it was.
        val text = String(bytes, Charsets.ISO_8859_1)
        val result = when {
            "x-www-form-urlencoded" in type -> pairs(text, fields)
            type.isEmpty() || "json" in type || type.startsWith("text/") -> json(text)
            else -> return null
        }
        return if (result == text) null else result.toByteArray(Charsets.ISO_8859_1)
    }

    private fun pairs(text: String, names: Set<String>): String = text.split('&').joinToString("&") { pair ->
        val eq = pair.indexOf('=')
        if (eq >= 0 && decoded(pair.substring(0, eq)).lowercase(Locale.ROOT) in names) {
            pair.substring(0, eq + 1) + MASK
        } else {
            pair
        }
    }

    private fun decoded(name: String): String =
        runCatching { URLDecoder.decode(name, "UTF-8") }.getOrDefault(name)

    private fun json(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] != '"') {
                out.append(text[i++])
                continue
            }
            val close = stringEnd(text, i)
            out.append(text, i, close)
            var next = skipSpace(text, close)
            val closed = close - 1 > i && text[close - 1] == '"'
            if (closed && next < text.length && text[next] == ':' && isField(text.substring(i + 1, close - 1))) {
                val value = skipSpace(text, next + 1)
                out.append(text, close, value)
                next = valueEnd(text, value)
                if (next > value) out.append('"').append(MASK).append('"')
                i = next
            } else {
                i = close
            }
        }
        return out.toString()
    }

    private fun isField(raw: String): Boolean {
        val name = String(raw.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
        val plain = if ('\\' !in name) name else UNICODE_ESCAPE.replace(name) { it.groupValues[1].toInt(16).toChar().toString() }
        return plain.lowercase(Locale.ROOT) in fields
    }

    /**
     * Past the closing quote of the string opening at [start], or where it was cut: the end of the text,
     * or of its line, since a JSON string holds no raw line break. Without the second, one stray quote
     * in a `text/event-stream` body would turn every string after it inside out, and their fields with them.
     */
    private fun stringEnd(text: String, start: Int): Int {
        var i = start + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> if (i + 1 < text.length && text[i + 1] !in LINE_BREAKS) i++
                '"' -> return i + 1
                in LINE_BREAKS -> return i
            }
            i++
        }
        return text.length
    }

    private fun valueEnd(text: String, start: Int): Int {
        if (start >= text.length) return start
        when (text[start]) {
            '"' -> return stringEnd(text, start)
            '{', '[' -> {
                var depth = 0
                var i = start
                while (i < text.length) {
                    when (text[i]) {
                        '"' -> { i = stringEnd(text, i); continue }
                        '{', '[' -> depth++
                        '}', ']' -> if (--depth == 0) return i + 1
                    }
                    i++
                }
                return text.length
            }
        }
        var i = start
        while (i < text.length && text[i] !in ",}]" && !text[i].isWhitespace()) i++
        return i
    }

    private fun skipSpace(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }

    private companion object {
        const val MASK = "**"
        const val LINE_BREAKS = "\r\n"
        val UNICODE_ESCAPE = Regex("\\\\u([0-9a-fA-F]{4})")
    }
}
