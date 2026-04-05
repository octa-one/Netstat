package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "http_requests",
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class HttpRequestEntity(
    @PrimaryKey val transactionId: Long,
    val method: String,
    val url: String,
    val host: String,
    val path: String,
    val scheme: String,
    val headers: String,
    val bodyRef: String?,
    val bodyPreview: String?,
    val contentType: String?,
    val size: Long,
)
