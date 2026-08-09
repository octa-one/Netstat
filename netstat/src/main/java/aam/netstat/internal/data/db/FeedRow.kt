package aam.netstat.internal.data.db

/**
 * One row of the feed, projected from `entries` and the HTTP tables it joins.
 *
 * Every column means one thing here. The version this replaced had `method` holding an HTTP method
 * *or* a frame opcode *or* an event kind depending on `type`, and `url` holding a URL *or* a
 * payload *or* an event's data — a sum type flattened into a product, which is what made the three
 * UNION branches have to agree by position and what let one of them silently drift a column short.
 *
 * A sub-entry inherits its connection's request columns (host, path, method) through the join, so
 * filtering the list by host narrows frames and events along with the transactions they belong to.
 * It has no response of its own, which is why a status-code filter drops it without anyone having
 * to say so.
 */
internal data class FeedRow(
    val id: Long,
    /** The connection a frame or event belongs to; null for a transaction. */
    val parentId: Long? = null,
    val type: String,
    val timestamp: Long,
    val status: String,
    val errorType: String? = null,
    val errorMessage: String? = null,
    val closedAt: Long? = null,
    val kind: String? = null,
    val eventCount: Int? = null,

    // --- sub-entry columns, null on a transaction ---
    val subtype: String? = null,
    val preview: String? = null,
    val size: Long? = null,
    val closeCode: Int? = null,
    val closeReason: String? = null,
    val gqlType: String? = null,
    val gqlOperationName: String? = null,
    val eventName: String? = null,
    val eventId: String? = null,

    // --- from http_requests, of this transaction or of a sub-entry's connection ---
    val method: String? = null,
    val url: String? = null,
    val host: String? = null,
    val path: String? = null,
    val requestSize: Long? = null,
    val opType: String? = null,
    val opName: String? = null,
    val gqlPersisted: Boolean = false,

    // --- from http_responses; always null for a sub-entry ---
    val statusCode: Int? = null,
    val responseSize: Long? = null,
    val durationMs: Long? = null,
    val contentType: String? = null,
    val gqlErrorCount: Int? = null,
    val gqlErrorCode: String? = null,

    // --- measured over the connection, and only on the frame that closes it (1b) ---
    val connectionFrames: Int? = null,
    val connectionLifetimeMs: Long? = null,

    val tags: String? = null,
) {
    fun tagList(): List<String> = tags?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    val isFrame: Boolean get() = type == EntryType.WS_FRAME
    val isWebSocket: Boolean get() = type == EntryType.WEBSOCKET
    val isStreamEvent: Boolean get() = type == EntryType.SSE_EVENT

    /** A frame or an event — something that belongs to a connection rather than being one. */
    val isSubEntry: Boolean get() = parentId != null

    /** A `text/event-stream` response — 3j's LIVE / ENDED row rather than a plain HTTP one. */
    val isStream: Boolean get() = kind == TransactionKind.SSE && !isStreamEvent
    val isGraphQl: Boolean get() = kind == TransactionKind.GRAPHQL || kind == TransactionKind.GRAPHQL_WS

    /** A stream still receiving: captured, not yet closed, and not a failure. */
    val isStreamOpen: Boolean get() = isStream && closedAt == null && status != "failed"

    /** The WebSocket close frame that ends a connection (1b). */
    val isCloseFrame: Boolean get() = isFrame && subtype.equals("close", ignoreCase = true)
}
