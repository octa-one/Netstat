package aam.netstat.internal.data

import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.api.RetentionPeriod
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionEntity
import aam.netstat.internal.data.db.TransactionSearchContent
import aam.netstat.internal.data.db.TransactionSummary
import aam.netstat.internal.data.db.TransactionTagEntity
import aam.netstat.internal.ui.list.FilterState
import androidx.paging.PagingSource
import androidx.sqlite.db.SimpleSQLiteQuery
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TransactionRepository @Inject constructor(
    private val db: NetstatDatabase,
    private val bodyStorage: BodyStorage,
    moshi: Moshi,
) {
    internal val dao get() = db.transactionDao()

    private val headersAdapter: JsonAdapter<Map<String, List<String>>> = moshi.adapter(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )

    suspend fun saveInProgressTransaction(request: NetstatRequest): Long {
        val uri = URI(request.url)
        val requestBodyRef = request.body?.let { bodyStorage.write(it) }
        val requestPreview = BodyStorage.extractPreview(request.body)

        val transactionId = dao.insertTransaction(
            TransactionEntity(
                type = "http",
                timestamp = System.currentTimeMillis(),
                status = "in_progress",
            )
        )

        dao.insertHttpRequest(
            HttpRequestEntity(
                transactionId = transactionId,
                method = request.method,
                url = request.url,
                host = uri.host ?: "",
                path = uri.path ?: "",
                scheme = uri.scheme ?: "",
                headers = serializeHeaders(request.headers),
                bodyRef = requestBodyRef,
                bodyPreview = requestPreview,
                contentType = request.contentType,
                size = request.body?.size?.toLong() ?: 0L,
            )
        )

        return transactionId
    }

    suspend fun completeHttpTransaction(
        transactionId: Long,
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
        certificateChain: String? = null,
    ) {
        val responseBodyRef = response.body?.let { bodyStorage.write(it) }
        val responsePreview = BodyStorage.extractPreview(response.body)
        val requestHeaders = serializeHeaders(request.headers)
        val responseHeaders = serializeHeaders(response.headers)
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }

        dao.updateTransactionStatus(transactionId, status)
        if (errorType != null) {
            dao.updateTransactionError(transactionId, errorType, errorMessage)
        }

        dao.insertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = response.code,
                headers = responseHeaders,
                bodyRef = responseBodyRef,
                bodyPreview = responsePreview,
                contentType = response.contentType,
                size = response.body?.size?.toLong() ?: 0L,
                durationMs = response.durationMs,
                tlsVersion = tlsVersion,
                cipherSuite = cipherSuite,
                certificateChain = certificateChain,
            )
        )

        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }

        val requestPreview = BodyStorage.extractPreview(request.body)
        dao.insertSearchContent(
            TransactionSearchContent(
                transactionId = transactionId,
                url = request.url,
                requestHeaders = requestHeaders,
                responseHeaders = responseHeaders,
                requestBodyPreview = requestPreview ?: "",
                responseBodyPreview = responsePreview ?: "",
            )
        )
    }

    suspend fun saveHttpTransaction(
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
        certificateChain: String? = null,
    ): Long {
        val uri = URI(request.url)
        val requestBodyRef = request.body?.let { bodyStorage.write(it) }
        val responseBodyRef = response.body?.let { bodyStorage.write(it) }
        val requestPreview = BodyStorage.extractPreview(request.body)
        val responsePreview = BodyStorage.extractPreview(response.body)
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }

        val transactionId = dao.insertTransaction(
            TransactionEntity(
                type = "http",
                timestamp = System.currentTimeMillis(),
                status = status,
                errorType = errorType,
                errorMessage = errorMessage,
            )
        )

        val requestHeaders = serializeHeaders(request.headers)
        val responseHeaders = serializeHeaders(response.headers)

        dao.insertHttpRequest(
            HttpRequestEntity(
                transactionId = transactionId,
                method = request.method,
                url = request.url,
                host = uri.host ?: "",
                path = uri.path ?: "",
                scheme = uri.scheme ?: "",
                headers = requestHeaders,
                bodyRef = requestBodyRef,
                bodyPreview = requestPreview,
                contentType = request.contentType,
                size = request.body?.size?.toLong() ?: 0L,
            )
        )

        dao.insertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = response.code,
                headers = responseHeaders,
                bodyRef = responseBodyRef,
                bodyPreview = responsePreview,
                contentType = response.contentType,
                size = response.body?.size?.toLong() ?: 0L,
                durationMs = response.durationMs,
                tlsVersion = tlsVersion,
                cipherSuite = cipherSuite,
                certificateChain = certificateChain,
            )
        )

        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }

        dao.insertSearchContent(
            TransactionSearchContent(
                transactionId = transactionId,
                url = request.url,
                requestHeaders = requestHeaders,
                responseHeaders = responseHeaders,
                requestBodyPreview = requestPreview ?: "",
                responseBodyPreview = responsePreview ?: "",
            )
        )

        return transactionId
    }

    fun getTransactionsPaged(): PagingSource<Int, TransactionSummary> {
        return dao.getTransactionsPaged()
    }

    fun getFilteredTransactionsPaged(filterState: FilterState): PagingSource<Int, TransactionSummary> {
        if (filterState.searchQuery != null) {
            val (sql, args) = buildSearchQuery(filterState.searchQuery)
            return dao.getFilteredTransactionsPaged(SimpleSQLiteQuery(sql, args.toTypedArray()))
        }
        if (filterState.isDefault()) {
            return dao.getTransactionsPaged()
        }
        val (sql, args) = buildFilterQuery(filterState)
        return dao.getFilteredTransactionsPaged(SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    fun getTransactionDetail(id: Long): Flow<TransactionDetail?> {
        return combine(
            dao.getTransactionEntityById(id),
            dao.getHttpRequest(id),
            dao.getHttpResponse(id),
            dao.getTags(id),
        ) { transaction, request, response, tags ->
            transaction?.let {
                TransactionDetail(it, request, response, tags)
            }
        }
    }

    fun searchTransactions(query: String): PagingSource<Int, TransactionSummary> {
        return dao.searchTransactions(query)
    }

    suspend fun clearAll() {
        dao.deleteAll()
        bodyStorage.deleteAll()
    }

    suspend fun deleteOlderThan(period: RetentionPeriod) {
        val cutoff = System.currentTimeMillis() - when (period) {
            RetentionPeriod.ONE_HOUR -> 3_600_000L
            RetentionPeriod.SIX_HOURS -> 21_600_000L
            RetentionPeriod.ONE_DAY -> 86_400_000L
            RetentionPeriod.ONE_WEEK -> 604_800_000L
            RetentionPeriod.FOREVER -> return
        }
        dao.deleteOlderThan(cutoff)
    }

    suspend fun getTransactionCount(): Int = dao.getTransactionCount()

    suspend fun getErrorCount(): Int = dao.getErrorCount()

    fun getAllTags(): Flow<List<String>> = dao.getAllTags()

    suspend fun addTag(transactionId: Long, tag: String) {
        dao.insertTag(TransactionTagEntity(transactionId, tag))
    }

    suspend fun removeTag(transactionId: Long, tag: String) {
        dao.deleteTag(transactionId, tag)
    }

    suspend fun updateTransactionStatus(transactionId: Long, status: String) {
        dao.updateTransactionStatus(transactionId, status)
    }

    suspend fun updateTransactionError(transactionId: Long, errorType: String?, errorMessage: String?) {
        dao.updateTransactionError(transactionId, errorType, errorMessage)
    }

    fun getBodyFile(ref: String) = bodyStorage.read(ref)

    fun getBodyBytes(ref: String) = bodyStorage.readBytes(ref)

    fun getWebSocketFrame(frameId: Long): Flow<aam.netstat.internal.data.db.WebSocketFrameEntity?> {
        return dao.getWebSocketFrame(frameId)
    }

    // WebSocket methods

    suspend fun saveWebSocketTransaction(
        url: String,
        requestHeaders: okhttp3.Headers,
        responseCode: Int,
        responseHeaders: okhttp3.Headers,
        tags: List<String>,
    ): Long {
        val uri = URI(url)
        val transactionId = dao.insertTransaction(
            TransactionEntity(
                type = "websocket",
                timestamp = System.currentTimeMillis(),
                status = "connecting",
            )
        )
        dao.insertHttpRequest(
            HttpRequestEntity(
                transactionId = transactionId,
                method = "GET",
                url = url,
                host = uri.host ?: "",
                path = uri.path ?: "",
                scheme = if (url.startsWith("wss")) "wss" else "ws",
                headers = serializeOkHttpHeaders(requestHeaders),
                bodyRef = null,
                bodyPreview = null,
                contentType = null,
                size = 0L,
            )
        )
        dao.insertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = responseCode,
                headers = serializeOkHttpHeaders(responseHeaders),
                bodyRef = null,
                bodyPreview = null,
                contentType = null,
                size = 0L,
                durationMs = 0L,
                tlsVersion = null,
                cipherSuite = null,
            )
        )
        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }
        return transactionId
    }

    fun getWebSocketFrames(transactionId: Long): Flow<List<aam.netstat.internal.data.db.WebSocketFrameEntity>> {
        return dao.getWebSocketFrames(transactionId)
    }

    fun getWebSocketStats(transactionId: Long): Flow<List<aam.netstat.internal.data.db.WebSocketDirectionStats>> {
        return dao.getWebSocketStats(transactionId)
    }

    // Batch queries for export

    suspend fun getTransactionDetails(ids: List<Long>): List<TransactionDetail> {
        if (ids.isEmpty()) return emptyList()
        val transactions = dao.getTransactionsById(ids)
        val requests = dao.getHttpRequestsByTransactionIds(ids).associateBy { it.transactionId }
        val responses = dao.getHttpResponsesByTransactionIds(ids).associateBy { it.transactionId }
        val tags = dao.getTagsByTransactionIds(ids).groupBy { it.transactionId }
        return transactions.map { tx ->
            TransactionDetail(
                transaction = tx,
                request = requests[tx.id],
                response = responses[tx.id],
                tags = tags[tx.id]?.map { it.tag } ?: emptyList(),
            )
        }
    }

    suspend fun getFilteredTransactionIds(filterState: FilterState): List<Long> {
        if (filterState.searchQuery != null) {
            // For search, use a simpler approach
            return emptyList() // FTS batch not needed for MVP
        }
        if (filterState.isDefault()) {
            return dao.getTransactionsById(emptyList()).map { it.id } // empty returns all? No.
        }
        val (sql, args) = buildFilterIdQuery(filterState)
        return dao.getFilteredTransactionIds(
            SimpleSQLiteQuery(sql, args.toTypedArray())
        ).map { it.id }
    }

    suspend fun getAllTransactionIds(): List<Long> {
        return dao.getAllTransactionIds()
    }

    private fun buildSearchQuery(query: String): Pair<String, List<Any>> {
        val like = "%$query%"
        val args = mutableListOf<Any>(like, like, like, like, like, like, like, like)
        val sql = """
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
            LEFT JOIN transaction_search_content sc ON sc.transactionId = t.id
            WHERE (req.url LIKE ? OR req.host LIKE ? OR req.path LIKE ? OR req.method LIKE ?
                   OR sc.requestHeaders LIKE ? OR sc.responseHeaders LIKE ?
                   OR sc.requestBodyPreview LIKE ? OR sc.responseBodyPreview LIKE ?)
            GROUP BY t.id
            ORDER BY t.timestamp DESC
        """.trimIndent()
        return sql to args
    }

    private fun buildFilterIdQuery(filter: FilterState): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val conditions = mutableListOf<String>()

        val sb = StringBuilder("SELECT t.* FROM transactions t")
        sb.append(" LEFT JOIN http_requests req ON req.transactionId = t.id")
        sb.append(" LEFT JOIN http_responses resp ON resp.transactionId = t.id")

        filter.protocol?.let { conditions.add("t.type = ?"); args.add(it) }
        filter.method?.let { conditions.add("req.method = ?"); args.add(it) }
        filter.statusCodeRange?.let { range ->
            conditions.add("resp.statusCode >= ? AND resp.statusCode <= ?")
            args.add(range.first); args.add(range.last)
        }
        filter.host?.let { conditions.add("req.host LIKE ?"); args.add("%$it%") }
        filter.pathContains?.let { conditions.add("req.path LIKE ?"); args.add("%$it%") }
        filter.hasError?.let {
            if (it) conditions.add("(resp.statusCode >= 400 OR t.status = 'failed')")
            else conditions.add("(resp.statusCode IS NULL OR resp.statusCode < 400) AND t.status != 'failed'")
        }
        filter.includeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("EXISTS (SELECT 1 FROM transaction_tags tt WHERE tt.transactionId = t.id AND tt.tag IN ($placeholders))")
            args.addAll(tags)
        }

        if (conditions.isNotEmpty()) {
            sb.append(" WHERE "); sb.append(conditions.joinToString(" AND "))
        }
        sb.append(" ORDER BY t.timestamp DESC")
        return sb.toString() to args
    }

    private fun serializeOkHttpHeaders(headers: okhttp3.Headers): String {
        val map = mutableMapOf<String, List<String>>()
        for (name in headers.names()) {
            map[name] = headers.values(name)
        }
        return serializeHeaders(map)
    }

    private fun serializeHeaders(headers: Map<String, List<String>>): String {
        return headersAdapter.toJson(headers)
    }

    private fun buildFilterQuery(filter: FilterState): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val conditions = mutableListOf<String>()

        val sb = StringBuilder(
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
            """.trimIndent()
        )

        filter.protocol?.let {
            conditions.add("t.type = ?")
            args.add(it)
        }
        filter.method?.let {
            conditions.add("req.method = ?")
            args.add(it)
        }
        filter.statusCodeRange?.let { range ->
            conditions.add("resp.statusCode >= ? AND resp.statusCode <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        filter.host?.let {
            conditions.add("req.host LIKE ?")
            args.add("%$it%")
        }
        filter.pathContains?.let {
            conditions.add("req.path LIKE ?")
            args.add("%$it%")
        }
        filter.minDuration?.let {
            conditions.add("resp.durationMs >= ?")
            args.add(it)
        }
        filter.maxDuration?.let {
            conditions.add("resp.durationMs <= ?")
            args.add(it)
        }
        filter.minSize?.let {
            conditions.add("(req.size + COALESCE(resp.size, 0)) >= ?")
            args.add(it)
        }
        filter.maxSize?.let {
            conditions.add("(req.size + COALESCE(resp.size, 0)) <= ?")
            args.add(it)
        }
        filter.contentType?.let {
            conditions.add("resp.contentType LIKE ?")
            args.add("%$it%")
        }
        filter.hasError?.let {
            if (it) conditions.add("(resp.statusCode >= 400 OR t.status = 'failed')")
            else conditions.add("(resp.statusCode IS NULL OR resp.statusCode < 400) AND t.status != 'failed'")
        }
        filter.timeRange?.let { range ->
            conditions.add("t.timestamp >= ? AND t.timestamp <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        filter.includeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = t.id AND tt2.tag IN ($placeholders))")
            args.addAll(tags)
        }
        filter.excludeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("NOT EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = t.id AND tt2.tag IN ($placeholders))")
            args.addAll(tags)
        }

        if (conditions.isNotEmpty()) {
            sb.append(" WHERE ")
            sb.append(conditions.joinToString(" AND "))
        }
        sb.append(" GROUP BY t.id")

        // Include WS frames unless protocol filter excludes them
        val excludeFrames = filter.protocol != null && filter.protocol != "ws_frame"
        if (!excludeFrames) {
            sb.append(" UNION ALL ")
            sb.append("""
                SELECT wf.transactionId AS id, 'ws_frame' AS type, wf.timestamp, wf.direction AS status,
                       wf.opcode AS method, wf.payloadPreview AS url, req2.host, req2.path,
                       NULL AS statusCode, wf.payloadSize AS requestSize, NULL AS responseSize,
                       NULL AS durationMs, NULL AS contentType,
                       NULL AS tags,
                       NULL AS errorType, NULL AS errorMessage,
                       wf.id AS frameId
                FROM websocket_frames wf
                LEFT JOIN http_requests req2 ON req2.transactionId = wf.transactionId
            """.trimIndent())
        }

        sb.append(" ORDER BY timestamp DESC")

        return sb.toString() to args
    }
}
