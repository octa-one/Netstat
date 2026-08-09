package aam.netstat.internal.data.db

/**
 * What the list header counts, measured through the filter the list is currently showing.
 *
 * These are counts of *transactions*, never of rows: the feed also carries a connection's frames
 * and stream events, and "128 requests" has to keep meaning 128 requests when 400 socket messages
 * are listed under them. Where the header does count rows — scoped to one connection (3i/3k/3L) —
 * it uses the result count instead, because there rows and entries are the same thing.
 */
internal data class FeedStats(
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
    /** `text/event-stream` responses — 3j's stream rows. */
    val streams: Int = 0,
    /** Of those, still receiving: not closed and not failed — 3j's "2 streaming". */
    val liveStreams: Int = 0,
)
