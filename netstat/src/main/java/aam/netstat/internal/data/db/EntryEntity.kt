package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One thing the feed can show: an HTTP transaction, a connection (a WebSocket today), or one
 * message of a connection.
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
 * Messages are one type whatever carries them. What they have in common — direction, a label to
 * filter and mute by, a name, a payload preview and whether that preview is all of it — is said in
 * the same columns, so the feed, the search and the mutes never name a protocol. What only one
 * protocol has (a close code) stays its own column.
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
    // (parentId, timestamp): a connection's messages by time — its newest, its rate window — read as a
    // range instead of every row of the socket. It also serves every parentId lookup, the foreign key's.
    indices = [Index("parentId", "timestamp"), Index("timestamp")],
)
internal data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null,
    /** One of [EntryType]. */
    val type: String,
    /**
     * A connection's wire protocol — one of [ConnectionProtocol]. Null on everything else: a
     * message reads its connection's (the feed projects it), and an HTTP row is HTTP.
     */
    val protocol: String? = null,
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
    /**
     * Name of the process that opened this row — [aam.netstat.internal.NetstatSession.processName].
     * With [sessionId] it says whether the row's run is over: same process and another id is a
     * previous instance; a process that is no longer running is a dead one. Null on sub-entries.
     */
    val process: String? = null,

    // --- transactions and connections ---
    val errorType: String? = null,
    val errorMessage: String? = null,
    /** A mock rule answered, failed or delayed this call, so it may not say what the server does. */
    val mocked: Boolean = false,
    /** When a connection ended; null while it is still live. */
    val closedAt: Long? = null,
    /**
     * The application protocol recognised on top of the transport — one of [TransactionKind]. Not
     * the wire protocol ([protocol]): a graphql-ws socket is a `websocket` connection of kind
     * `graphql-ws`, and the upgrade from plain to graphql-ws relies on this starting out null.
     */
    val kind: String? = null,

    // --- messages ---
    /**
     * What kind of message this is at the transport: a frame's opcode ("text", "binary", "close",
     * "ping"). A real column rather than a JSON field because design 1g filters on it.
     */
    val subtype: String? = null,
    /**
     * What the message says it is, in its protocol's words: a graphql-ws message type ("next",
     * "ka"), a host's own label. The word a mute and the "Message ▾" menu use;
     * null where the protocol names nothing, and then [subtype] stands in.
     */
    val label: String? = null,
    /**
     * What the message is about: the GraphQL operation a frame belongs to (resolved from its
     * subscription id), later an MQTT topic. Searchable, unlike [label].
     */
    val name: String? = null,
    /** The payload, truncated to the body preview budget. */
    val preview: String? = null,
    /** Body file holding the whole payload, when it outgrew the preview. */
    val bodyRef: String? = null,
    /** Bytes the payload occupied on the wire. */
    val size: Long? = null,
    /** The payload is text, so its preview is something to search rather than a placeholder. */
    val isText: Boolean = false,
    /**
     * [preview] holds the whole payload. Together with [isText] it is the search rule, decided at
     * capture where the protocol is known: whole text is searched, cut-off text is counted as
     * omitted, binary is neither.
     */
    val previewComplete: Boolean = false,
    val closeCode: Int? = null,
    val closeReason: String? = null,
    /**
     * A small binary message's bytes — one that fits the preview budget and so gets no file. Its
     * [preview] is a `[binary, 12 B]` placeholder, which is no use to an export or a hex view.
     */
    val payload: ByteArray? = null,
    /**
     * Messages of this connection the recorder dropped because its queue was over budget
     * ([aam.netstat.internal.data.ConnectionRecorder]). Null when none were.
     */
    val droppedMessages: Int? = null,
)

/** Values of [EntryEntity.type]. */
internal object EntryType {
    /** An HTTP exchange. */
    const val HTTP = "http"
    /** A long-lived connection with an open / closed lifecycle; [EntryEntity.protocol] says which. */
    const val CONNECTION = "connection"
    /** One message of a connection — always has a parent. */
    const val MESSAGE = "message"
}

/** Values of [EntryEntity.protocol] — what a [EntryType.CONNECTION] speaks on the wire. */
internal object ConnectionProtocol {
    const val WEBSOCKET = "websocket"
}

/** Values of [EntryEntity.kind] — the application protocol layered on the transport. */
internal object TransactionKind {
    /** GraphQL over HTTP — a POST whose body carried a document or a persisted-query hash. */
    const val GRAPHQL = "graphql"
    /** A WebSocket speaking graphql-ws / graphql-transport-ws. */
    const val GRAPHQL_WS = "graphql-ws"

    /**
     * Whether a protocol filter value names one of these rather than a connection's protocol: the
     * one `protocol=` filter covers both, and these win a clash (a connection reported as "graphql").
     */
    fun isApplicationKind(value: String): Boolean = value == GRAPHQL || value == GRAPHQL_WS
}
