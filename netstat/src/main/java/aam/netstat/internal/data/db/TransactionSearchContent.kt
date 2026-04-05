package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "transaction_search_content")
internal data class TransactionSearchContent(
    @PrimaryKey val transactionId: Long,
    val url: String,
    val requestHeaders: String,
    val responseHeaders: String,
    val requestBodyPreview: String,
    val responseBodyPreview: String,
)

@Fts4(contentEntity = TransactionSearchContent::class)
@Entity(tableName = "transaction_search_fts")
internal data class TransactionSearchFts(
    val url: String,
    val requestHeaders: String,
    val responseHeaders: String,
    val requestBodyPreview: String,
    val responseBodyPreview: String,
)
