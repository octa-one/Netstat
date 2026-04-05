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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.json.JSONObject
import java.net.URI

internal class TransactionRepository(
    private val db: NetstatDatabase,
    private val bodyStorage: BodyStorage,
) {
    private val dao get() = db.transactionDao()

    suspend fun saveHttpTransaction(
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
    ): Long {
        val uri = URI(request.url)
        val requestBodyRef = request.body?.let { bodyStorage.write(it) }
        val responseBodyRef = response.body?.let { bodyStorage.write(it) }
        val requestPreview = BodyStorage.extractPreview(request.body)
        val responsePreview = BodyStorage.extractPreview(response.body)
        val isError = response.code >= 400
        val status = if (isError) "error" else "complete"

        val transactionId = dao.insertTransaction(
            TransactionEntity(
                type = "http",
                timestamp = System.currentTimeMillis(),
                status = status,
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
            return dao.searchTransactions(filterState.searchQuery)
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

    fun getBodyFile(ref: String) = bodyStorage.read(ref)

    fun getBodyBytes(ref: String) = bodyStorage.readBytes(ref)

    private fun serializeHeaders(headers: Map<String, List<String>>): String {
        val json = JSONObject()
        for ((key, values) in headers) {
            val arr = org.json.JSONArray()
            values.forEach { arr.put(it) }
            json.put(key, arr)
        }
        return json.toString()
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
                   GROUP_CONCAT(tt.tag) AS tags
            FROM transactions t
            LEFT JOIN http_requests req ON req.transactionId = t.id
            LEFT JOIN http_responses resp ON resp.transactionId = t.id
            LEFT JOIN transaction_tags tt ON tt.transactionId = t.id
            """.trimIndent()
        )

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
            if (it) conditions.add("resp.statusCode >= 400")
            else conditions.add("(resp.statusCode IS NULL OR resp.statusCode < 400)")
        }
        filter.timeRange?.let { range ->
            conditions.add("t.timestamp >= ? AND t.timestamp <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        filter.includeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("EXISTS (SELECT 1 FROM transaction_tags tt WHERE tt.transactionId = t.id AND tt.tag IN ($placeholders))")
            args.addAll(tags)
        }
        filter.excludeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("NOT EXISTS (SELECT 1 FROM transaction_tags tt WHERE tt.transactionId = t.id AND tt.tag IN ($placeholders))")
            args.addAll(tags)
        }

        if (conditions.isNotEmpty()) {
            sb.append(" WHERE ")
            sb.append(conditions.joinToString(" AND "))
        }
        sb.append(" GROUP BY t.id")
        sb.append(" ORDER BY t.timestamp DESC")

        return sb.toString() to args
    }
}
