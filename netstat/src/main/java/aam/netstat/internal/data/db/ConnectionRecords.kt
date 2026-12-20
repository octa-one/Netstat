package aam.netstat.internal.data.db

/**
 * One message of a connection as its screen reads it back from its [EntryEntity]. Adapters do not
 * build these: they report frames to [aam.netstat.internal.data.ConnectionRecorder].
 */
internal data class WebSocketFrameRecord(
    val id: Long = 0,
    val transactionId: Long,
    val timestamp: Long,
    /** "sent" or "received". */
    val direction: String,
    val opcode: String,
    val payloadRef: String? = null,
    val payloadPreview: String? = null,
    val payloadSize: Long = 0,
    val closeCode: Int? = null,
    val closeReason: String? = null,
    /** What the message calls itself: a graphql-ws type (3k) or a host's label. */
    val gqlType: String? = null,
    val gqlOperationName: String? = null,
    /** A small binary payload's bytes ([EntryEntity.payload]); its preview is only a placeholder. */
    val payload: ByteArray? = null,
)

internal fun EntryEntity.toFrameRecord() = WebSocketFrameRecord(
    id = id,
    transactionId = parentId ?: 0,
    timestamp = timestamp,
    direction = status,
    opcode = subtype.orEmpty(),
    payloadRef = bodyRef,
    payloadPreview = preview,
    payloadSize = size ?: 0,
    closeCode = closeCode,
    closeReason = closeReason,
    gqlType = label,
    gqlOperationName = name,
    payload = payload,
)

/** Direction totals of one connection — the sent/received split of the analytics screen (2r). */
internal data class WebSocketDirectionStats(
    val direction: String,
    val count: Int,
    val totalSize: Long,
)

/**
 * What the connection screens need of a connection's messages, answered by the database rather
 * than by loading them: a chatty socket holds thousands, and the screens re-read on every write.
 */
internal data class ConnectionMessageSummary(
    /** The newest message's time; null when it has none. */
    val lastAt: Long?,
    /** The newest message that carried a close code (a WebSocket close frame): its code, reason, time. */
    val closeCode: Int?,
    val closeReason: String?,
    val closeAt: Long?,
)

/** How many of a connection's messages fall in one [RATE_TICK_MS] slice — the rate chart's input. */
internal data class RateTick(
    /** The slice, as `timestamp / RATE_TICK_MS`. */
    val tick: Long,
    val count: Int,
)

/** The rate chart's resolution: fine enough for 30 bars over a few seconds, coarse enough to stay small. */
internal const val RATE_TICK_MS = 100L
