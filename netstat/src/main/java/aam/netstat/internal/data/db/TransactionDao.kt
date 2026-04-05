package aam.netstat.internal.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
internal interface TransactionDao {

    @Insert
    suspend fun insertTransaction(entity: TransactionEntity): Long

    @Insert
    suspend fun insertHttpRequest(entity: HttpRequestEntity)

    @Insert
    suspend fun insertHttpResponse(entity: HttpResponseEntity)

    @Insert
    suspend fun insertTag(entity: TransactionTagEntity)

    @Insert
    suspend fun insertTags(entities: List<TransactionTagEntity>)

    @Insert
    suspend fun insertSearchContent(entity: TransactionSearchContent)

    @Query(
        """
        SELECT t.id, t.type, t.timestamp, t.status,
               req.method, req.url, req.host, req.path,
               resp.statusCode, req.size AS requestSize, resp.size AS responseSize,
               resp.durationMs, resp.contentType,
               GROUP_CONCAT(tt.tag) AS tags
        FROM transactions t
        LEFT JOIN http_requests req ON req.transactionId = t.id
        LEFT JOIN http_responses resp ON resp.transactionId = t.id
        LEFT JOIN transaction_tags tt ON tt.transactionId = t.id
        GROUP BY t.id
        ORDER BY t.timestamp DESC
        """
    )
    fun getTransactionsPaged(): PagingSource<Int, TransactionSummary>

    @RawQuery(observedEntities = [TransactionEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class])
    fun getFilteredTransactionsPaged(query: SupportSQLiteQuery): PagingSource<Int, TransactionSummary>

    @Transaction
    @Query("SELECT * FROM transactions WHERE id = :id")
    fun getTransactionEntityById(id: Long): Flow<TransactionEntity?>

    @Query("SELECT * FROM http_requests WHERE transactionId = :id")
    fun getHttpRequest(id: Long): Flow<HttpRequestEntity?>

    @Query("SELECT * FROM http_responses WHERE transactionId = :id")
    fun getHttpResponse(id: Long): Flow<HttpResponseEntity?>

    @Query("SELECT tag FROM transaction_tags WHERE transactionId = :id")
    fun getTags(id: Long): Flow<List<String>>

    @Query(
        """
        SELECT t.id, t.type, t.timestamp, t.status,
               req.method, req.url, req.host, req.path,
               resp.statusCode, req.size AS requestSize, resp.size AS responseSize,
               resp.durationMs, resp.contentType,
               GROUP_CONCAT(tt.tag) AS tags
        FROM transaction_search_content sc
        JOIN transaction_search_fts fts ON sc.rowid = fts.rowid
        JOIN transactions t ON t.id = sc.transactionId
        LEFT JOIN http_requests req ON req.transactionId = t.id
        LEFT JOIN http_responses resp ON resp.transactionId = t.id
        LEFT JOIN transaction_tags tt ON tt.transactionId = t.id
        WHERE transaction_search_fts MATCH :query
        GROUP BY t.id
        ORDER BY t.timestamp DESC
        """
    )
    fun searchTransactions(query: String): PagingSource<Int, TransactionSummary>

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @Query("DELETE FROM transactions WHERE timestamp < :timestamp")
    suspend fun deleteOlderThan(timestamp: Long)

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun getTransactionCount(): Int

    @Query("SELECT COUNT(*) FROM transactions t JOIN http_responses r ON r.transactionId = t.id WHERE r.statusCode >= 400")
    suspend fun getErrorCount(): Int

    @Query("SELECT DISTINCT tag FROM transaction_tags ORDER BY tag")
    fun getAllTags(): Flow<List<String>>

    @Query("DELETE FROM transaction_tags WHERE transactionId = :transactionId AND tag = :tag")
    suspend fun deleteTag(transactionId: Long, tag: String)
}
