package aam.netstat.internal.data.db

/**
 * One row of the feed, projected from `entries` and the HTTP tables it joins.
 *
 * Every column means one thing here. The version this replaced had `method` holding an HTTP method
 * *or* a frame opcode depending on `type`, and `url` holding a URL *or* a
 * payload — a sum type flattened into a product, which is what made the three
 * UNION branches have to agree by position and what let one of them silently drift a column short.
 *
 * A sub-entry inherits its connection's request columns (host, path, method) through the join, so
 * filtering the list by host narrows messages along with the transactions they belong to.
 * It has no response of its own, which is why a status-code filter drops it without anyone having
 * to say so.
 */
internal data class FeedRow(
    val id: Long,
    /** The connection a message belongs to; null for a transaction. */
    val parentId: Long? = null,
    val type: String,
    val timestamp: Long,
    val status: String,
    val errorType: String? = null,
    val errorMessage: String? = null,
    /** See [EntryEntity.mocked]. */
    val mocked: Boolean = false,
    val closedAt: Long? = null,
    val kind: String? = null,
    /** A connection's wire protocol — on a message, its connection's. */
    val protocol: String? = null,

    // --- message columns, null on a transaction ---
    val subtype: String? = null,
    val preview: String? = null,
    val size: Long? = null,
    val closeCode: Int? = null,
    val closeReason: String? = null,
    /** graphql-ws message type, or a host's own label — see [EntryEntity.label]. */
    val label: String? = null,
    /** The operation (or, later, topic) a message belongs to — see [EntryEntity.name]. */
    val name: String? = null,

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
    /** The bytes stored; a [responseTruncated] body was longer, by [responseFullSize] when known. */
    val responseSize: Long? = null,
    val responseTruncated: Boolean = false,
    val responseFullSize: Long? = null,
    val durationMs: Long? = null,
    val contentType: String? = null,
    val gqlErrorCount: Int? = null,
    val gqlErrorCode: String? = null,
    /** The start of a 4xx or 5xx response's body, which often says why. Null on any other row. */
    val errorBody: String? = null,

    // --- the frame count, measured on the socket's own row only ---
    val connectionFrames: Int? = null,

    val tags: String? = null,
) {
    fun tagList(): List<String> = tags?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    /** A message of a connection, whatever its protocol: a WebSocket frame, an MQTT packet. */
    val isFrame: Boolean get() = type == EntryType.MESSAGE
    /** A connection's own row, whatever its protocol — [protocol] says which. */
    val isConnection: Boolean get() = type == EntryType.CONNECTION

    /** The close frame that ends a connection (1b) — only a WebSocket writes one. */
    val isCloseFrame: Boolean get() = isFrame && subtype.equals("close", ignoreCase = true)
}
