package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transactionId", "tag"],
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class TransactionTagEntity(
    val transactionId: Long,
    val tag: String,
)
