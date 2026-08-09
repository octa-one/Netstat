package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One thing the feed can show: an HTTP transaction, a WebSocket connection, one frame of that
 * connection, or one event of a server-sent-events response.
 *
 * These used to be three tables stitched together by a `UNION ALL` whose branches had to agree,
 * column for column, in three separate query strings. They did not — one branch drifted a column
 * short and every filtered list would have failed at runtime, somewhere Room cannot check. The
 * shape was the cause: a feed row is a *sum* of four cases, and three tables joined by position is
 * the one way SQL lets you model that wrong.
 *
 * So they are one table, discriminated by [type]. Nothing is stored as JSON, because `json_extract`
 * is not dependable on the API 28 devices this library still supports; the case-specific fields are
 * plain nullable columns instead. SQLite stores a NULL in about a byte, and every one of them stays
 * queryable and indexable — which JSON would not have been.
 *
 * @param parentId the connection a sub-entry belongs to; null for a transaction. Cascades, so
 *   deleting a socket takes its frames with it.
 */
@Entity(
    tableName = "entries",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
        parentColumns = ["id"],
        childColumns = ["parentId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("parentId"), Index("timestamp")],
)
internal data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null,
    /** One of [EntryType]. */
    val type: String,
    val timestamp: Long,
    /**
     * A transaction's lifecycle state ("in_progress", "complete", "error", "failed") or a
     * connection's ("connecting", "open", "closing", "closed"). For a sub-entry it is the
     * direction: "sent" / "received".
     *
     * "interrupted" is terminal and belongs to both: the process died while this was still running,
     * so the capture stops where it stops. It is not "failed" — nothing went wrong on the wire.
     */
    val status: String,
    /**
     * The run of the process that opened this row — [aam.netstat.internal.NetstatSession]. Set on
     * transactions and connections, null on sub-entries, which are terminal the moment they are
     * written. A row whose id is not the current one can no longer be completed by anyone, which is
     * how the startup sweep tells traffic abandoned by a dead process from traffic in flight now.
     */
    val sessionId: Long? = null,

    // --- transactions and connections ---
    val errorType: String? = null,
    val errorMessage: String? = null,
    /** When a connection or stream ended; null while it is still live. */
    val closedAt: Long? = null,
    /** The application protocol recognised on top of [type] — one of [TransactionKind]. */
    val kind: String? = null,
    /** Events recorded for a server-sent-events response so far (3j's "128 events"). */
    val eventCount: Int? = null,

    // --- sub-entries: a WebSocket frame or a stream event ---
    /**
     * What kind of sub-entry this is: a frame's opcode ("text", "binary", "close", "ping") or an
     * event's kind ("event", "comment", "retry"). A real column rather than a JSON field because
     * design 1g and 3L both filter on it.
     */
    val subtype: String? = null,
    /** The frame's payload or the event's `data`, truncated to the body preview budget. */
    val preview: String? = null,
    /** Body file holding the whole payload, when it outgrew the preview. */
    val bodyRef: String? = null,
    /** Bytes the payload occupied on the wire. */
    val size: Long? = null,
    val closeCode: Int? = null,
    val closeReason: String? = null,
    /** graphql-ws message type of a text frame — "subscribe", "next", "error", … (3k). */
    val gqlType: String? = null,
    /** Operation the frame belongs to, resolved from the subscription id (3k). */
    val gqlOperationName: String? = null,
    /** The `event:` name of a stream event (3L). */
    val eventName: String? = null,
    /** The `id:` an event set, i.e. the last-event-id it carries. */
    val eventId: String? = null,
    /** Milliseconds from a `retry:` line. */
    val retryMs: Long? = null,
)

/** Values of [EntryEntity.type]. */
internal object EntryType {
    const val HTTP = "http"
    const val WEBSOCKET = "websocket"
    const val WS_FRAME = "ws_frame"
    const val SSE_EVENT = "sse_event"

    /** The two that hang off a connection rather than standing on their own. */
    val SUB_ENTRIES = listOf(WS_FRAME, SSE_EVENT)
}

/** Values of [EntryEntity.kind] — the application protocol layered on the transport. */
internal object TransactionKind {
    /** GraphQL over HTTP — a POST whose body carried a document or a persisted-query hash. */
    const val GRAPHQL = "graphql"
    /** A WebSocket speaking graphql-ws / graphql-transport-ws. */
    const val GRAPHQL_WS = "graphql-ws"
    /** A `text/event-stream` response captured incrementally. */
    const val SSE = "sse"
}
