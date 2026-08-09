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
