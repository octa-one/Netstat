package aam.netstat.internal.data.db

import androidx.annotation.RestrictTo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "websocket_frames",
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("transactionId")],
)
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
data class WebSocketFrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val timestamp: Long,
    val direction: String,
    val opcode: String,
    val payloadRef: String?,
    val payloadPreview: String?,
    val payloadSize: Long,
    val closeCode: Int?,
    val closeReason: String?,
)

internal data class WebSocketDirectionStats(
    val direction: String,
    val count: Int,
    val totalSize: Long,
)
