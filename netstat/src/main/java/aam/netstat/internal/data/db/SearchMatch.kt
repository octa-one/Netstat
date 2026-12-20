package aam.netstat.internal.data.db

/**
 * Why a row is in the search results, when the card does not already show it.
 *
 * Search reaches into headers and bodies, neither of which a list card displays. Without this, a
 * result whose only hit is in a response body looks like the search misfired — the query is
 * nowhere on the card, and there is no way to tell a real match from a bug.
 *
 * @param field where it matched, in the user's terms: "response body", "request header", …
 * @param excerpt the hit with a little context around it, already collapsed to one line.
 */
internal data class SearchMatch(
    val field: String,
    val excerpt: String,
)

/** `…{"user":{"name":"Ada"…` — [query] with up to 24/40 characters of surrounding context. */
internal fun excerptAround(text: String?, query: String): String? {
    if (text.isNullOrBlank()) return null
    val index = text.indexOf(query, ignoreCase = true)
    if (index < 0) return null
    val start = (index - 24).coerceAtLeast(0)
    val end = (index + query.length + 40).coerceAtMost(text.length)
    return buildString {
        if (start > 0) append('…')
        append(text.substring(start, end).replace('\n', ' ').replace('\r', ' '))
        if (end < text.length) append('…')
    }
}

/**
 * Why a message matched, when its card's title does not show it: the title is a payload's
 * first line, and a hit further down — or further along — is otherwise invisible. Null when the
 * visible title already has it, or when the payload does not (an operation-name hit, say).
 *
 * [shown] is the text the row shows the payload in, over [lines] lines.
 *
 * Unlike a transaction's, this needs no lookup — the payload a search reads is the preview the row
 * already carries.
 */
internal fun payloadMatch(payload: String?, shown: String, query: String, lines: Int = 1): SearchMatch? {
    if (query.isBlank()) return null
    if (isShown(shown, query, lines)) return null
    return excerptAround(payload, query)?.let { SearchMatch("payload", it) }
}

/**
 * Whether [query] can be seen in [shown], cut after [lines]. A payload is often one long line of JSON,
 * and a row shows only its start: a hit past that is as invisible as one on another line.
 */
internal fun isShown(shown: String, query: String, lines: Int): Boolean =
    shown.indexOf(query, ignoreCase = true) in 0 until VISIBLE_TITLE_CHARS * lines - query.length

/** Roughly what one line of a row's title shows on a phone before it ellipsizes. */
private const val VISIBLE_TITLE_CHARS = 36
