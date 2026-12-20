package aam.netstat.internal.data.db

/**
 * What the list header counts, measured through the filter the list is currently showing.
 *
 * These are counts of *transactions*, never of rows — [messages] apart, which is named as such: the
 * feed also carries a connection's messages, and "128 requests" has to keep meaning 128 requests when 400 socket messages
 * are listed under them. Where the header does count rows — scoped to one connection (3i/3k) —
 * it uses the result count instead, because there rows and entries are the same thing.
 */
internal data class FeedStats(
    /**
     * Messages the list shows alongside [total] — the one row count here, so the
     * header can say "8 requests · 42 messages" when the feed is mostly a socket. Measured through
     * the same conditions as the list, mutes included.
     */
    val messages: Int = 0,
    val total: Int = 0,
    /** Transport failures and 4xx/5xx — design 1b's red "8 errors". */
    val errors: Int = 0,
    /** GraphQL operations over either transport — 3c's "41 operations". */
    val operations: Int = 0,
    /**
     * Operations whose response body carried `errors`. Counts only bodies that were parsed, so a
     * body we never read is neither reported clean nor reported failing.
     */
    val operationErrors: Int = 0,
)
