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

    @Insert
    suspend fun insertTiming(entity: TransactionTimingEntity)

    @Query("SELECT * FROM transaction_timings WHERE transactionId = :id")
    fun getTiming(id: Long): Flow<TransactionTimingEntity?>

    @Query(
        """
        SELECT t.id, t.type, t.timestamp, t.status,
               req.method, req.url, req.host, req.path,
               resp.statusCode, req.size AS requestSize, resp.size AS responseSize,
               resp.durationMs, resp.contentType,
               GROUP_CONCAT(tt.tag) AS tags,
               t.errorType, t.errorMessage,
               NULL AS frameId
        FROM transactions t
        LEFT JOIN http_requests req ON req.transactionId = t.id
        LEFT JOIN http_responses resp ON resp.transactionId = t.id
        LEFT JOIN transaction_tags tt ON tt.transactionId = t.id
        GROUP BY t.id
        UNION ALL
        SELECT wf.transactionId AS id, 'ws_frame' AS type, wf.timestamp, wf.direction AS status,
               wf.opcode AS method, wf.payloadPreview AS url, req2.host, req2.path,
               NULL AS statusCode, wf.payloadSize AS requestSize, NULL AS responseSize,
               NULL AS durationMs, NULL AS contentType,
               NULL AS tags,
               NULL AS errorType, NULL AS errorMessage,
               wf.id AS frameId
        FROM websocket_frames wf
        LEFT JOIN http_requests req2 ON req2.transactionId = wf.transactionId
        ORDER BY timestamp DESC
        """
    )
    fun getTransactionsPaged(): PagingSource<Int, TransactionSummary>

    @RawQuery(observedEntities = [TransactionEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class, WebSocketFrameEntity::class])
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
               GROUP_CONCAT(tt.tag) AS tags,
               t.errorType, t.errorMessage,
               NULL AS frameId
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

    @Query("SELECT COUNT(*) FROM transactions t LEFT JOIN http_responses r ON r.transactionId = t.id WHERE r.statusCode >= 400 OR t.status = 'failed'")
    suspend fun getErrorCount(): Int

    @Query("SELECT COUNT(*) FROM transactions")
    fun observeTransactionCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions t LEFT JOIN http_responses r ON r.transactionId = t.id WHERE r.statusCode >= 400 OR t.status = 'failed'")
    fun observeErrorCount(): Flow<Int>

    @Query("UPDATE transactions SET status = :status WHERE id = :id")
    suspend fun updateTransactionStatus(id: Long, status: String)

    @Query("UPDATE transactions SET errorType = :errorType, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateTransactionError(id: Long, errorType: String?, errorMessage: String?)

    @Query("SELECT DISTINCT tag FROM transaction_tags ORDER BY tag")
    fun getAllTags(): Flow<List<String>>

    @Query("DELETE FROM transaction_tags WHERE transactionId = :transactionId AND tag = :tag")
    suspend fun deleteTag(transactionId: Long, tag: String)

    // WebSocket frame methods
    @Insert
    suspend fun insertWebSocketFrames(frames: List<WebSocketFrameEntity>)

    @Insert
    suspend fun insertWebSocketFrame(frame: WebSocketFrameEntity): Long

    @Query("SELECT * FROM websocket_frames WHERE transactionId = :transactionId ORDER BY timestamp ASC")
    fun getWebSocketFrames(transactionId: Long): Flow<List<WebSocketFrameEntity>>

    @Query("SELECT * FROM websocket_frames WHERE id = :frameId")
    fun getWebSocketFrame(frameId: Long): Flow<WebSocketFrameEntity?>

    @Query("""
        SELECT direction, COUNT(*) as count, SUM(payloadSize) as totalSize
        FROM websocket_frames
        WHERE transactionId = :transactionId
        GROUP BY direction
    """)
    fun getWebSocketStats(transactionId: Long): Flow<List<WebSocketDirectionStats>>

    // Batch queries for export
    @Query("SELECT * FROM transactions WHERE id IN (:ids) ORDER BY timestamp ASC")
    suspend fun getTransactionsById(ids: List<Long>): List<TransactionEntity>

    @Query("SELECT * FROM http_requests WHERE transactionId IN (:ids)")
    suspend fun getHttpRequestsByTransactionIds(ids: List<Long>): List<HttpRequestEntity>

    @Query("SELECT * FROM http_responses WHERE transactionId IN (:ids)")
    suspend fun getHttpResponsesByTransactionIds(ids: List<Long>): List<HttpResponseEntity>

    @Query("SELECT * FROM transaction_tags WHERE transactionId IN (:ids)")
    suspend fun getTagsByTransactionIds(ids: List<Long>): List<TransactionTagEntity>

    @RawQuery
    suspend fun getFilteredTransactionIds(query: SupportSQLiteQuery): List<TransactionEntity>

    @RawQuery
    suspend fun rawCount(query: SupportSQLiteQuery): Int

    @Query("SELECT id FROM transactions ORDER BY timestamp DESC")
    suspend fun getAllTransactionIds(): List<Long>
}
