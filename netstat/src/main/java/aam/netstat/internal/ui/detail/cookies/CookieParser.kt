package aam.netstat.internal.ui.detail.cookies

import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.REDACTION_SENTINEL

internal data class ParsedCookie(
    val name: String,
    val value: String,
    val domain: String? = null,
    val path: String? = null,
    val expires: String? = null,
    val maxAge: Long? = null,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val sameSite: String? = null,
)

/**
 * Splits the captured `Cookie` / `Set-Cookie` headers into individual cookies.
 *
 * Redaction happens per header, not per cookie: a configured `redactHeaders = setOf("Cookie")` stores the
 * whole header value as [REDACTION_SENTINEL]. Rather than silently yielding nothing, the parser
 * emits one entry carrying the sentinel so the viewer can show the masked row of design 1u.
 */
internal object CookieParser {

    fun parseSetCookieHeaders(headersJson: String?): List<ParsedCookie> {
        val headers = HeaderParser.parse(headersJson)
        val setCookieValues = headers
            .filter { it.first.equals("Set-Cookie", ignoreCase = true) }
            .flatMap { it.second }
        return setCookieValues.mapNotNull { value ->
            if (value.trim() == REDACTION_SENTINEL) {
                ParsedCookie(name = "Set-Cookie", value = REDACTION_SENTINEL)
            } else {
                parseSetCookie(value)
            }
        }
    }

    fun parseCookieHeader(headersJson: String?): List<Pair<String, String>> {
        val headers = HeaderParser.parse(headersJson)
        val cookieValues = headers
            .filter { it.first.equals("Cookie", ignoreCase = true) }
            .flatMap { it.second }
        return cookieValues.flatMap { value ->
            if (value.trim() == REDACTION_SENTINEL) {
                listOf("Cookie" to REDACTION_SENTINEL)
            } else {
                value.split(";").mapNotNull { pair ->
                    val parts = pair.trim().split("=", limit = 2)
                    if (parts.size == 2) parts[0].trim() to parts[1].trim()
                    else null
                }
            }
        }
    }

    private fun parseSetCookie(header: String): ParsedCookie? {
        val parts = header.split(";").map { it.trim() }
        if (parts.isEmpty()) return null
        val nameValue = parts[0].split("=", limit = 2)
        if (nameValue.size < 2) return null
        val name = nameValue[0].trim()
        val value = nameValue[1].trim()

        var domain: String? = null
        var path: String? = null
        var expires: String? = null
        var maxAge: Long? = null
        var secure = false
        var httpOnly = false
        var sameSite: String? = null

        for (i in 1 until parts.size) {
            val attr = parts[i]
            val attrParts = attr.split("=", limit = 2)
            val attrName = attrParts[0].trim().lowercase()
            val attrValue = attrParts.getOrNull(1)?.trim()

            when (attrName) {
                "domain" -> domain = attrValue
                "path" -> path = attrValue
                "expires" -> expires = attrValue
                "max-age" -> maxAge = attrValue?.toLongOrNull()
                "secure" -> secure = true
                "httponly" -> httpOnly = true
                "samesite" -> sameSite = attrValue
            }
        }

        return ParsedCookie(name, value, domain, path, expires, maxAge, secure, httpOnly, sameSite)
    }
}
