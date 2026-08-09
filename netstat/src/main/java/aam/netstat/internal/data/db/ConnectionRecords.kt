package aam.netstat.internal.data.db

import androidx.annotation.RestrictTo

/**
 * One WebSocket frame, as a transport adapter reports it and as the frame screen reads it back.
 *
 * Deliberately not the storage type: frames live in [EntryEntity] alongside everything else the
 * feed shows, and an adapter has no business knowing that. It hands over a frame; where it lands
 * is the repository's problem.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
data class WebSocketFrameRecord(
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
    /** graphql-ws message type, filled in by the frame buffer when the payload is one (3k). */
    val gqlType: String? = null,
    val gqlOperationName: String? = null,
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
    gqlType = gqlType,
    gqlOperationName = gqlOperationName,
)

internal fun WebSocketFrameRecord.toEntry() = EntryEntity(
    parentId = transactionId,
    type = EntryType.WS_FRAME,
    timestamp = timestamp,
    status = direction,
    subtype = opcode,
    preview = payloadPreview,
    bodyRef = payloadRef,
    size = payloadSize,
    closeCode = closeCode,
    closeReason = closeReason,
    gqlType = gqlType,
    gqlOperationName = gqlOperationName,
)

/** Direction totals of one connection — the sent/received split of the analytics screen (2r). */
internal data class WebSocketDirectionStats(
    val direction: String,
    val count: Int,
    val totalSize: Long,
)
