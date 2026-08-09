package aam.netstat.internal.data

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.api.RetentionPeriod
import aam.netstat.internal.NetstatSession
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.FEED_COLUMNS
import aam.netstat.internal.data.db.FEED_FROM
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.FeedStats
import aam.netstat.internal.data.db.GraphQlErrorCapture
import aam.netstat.internal.data.db.GraphQlErrorSerializer
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.KIND_EXPR
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.data.db.PinningSerializer
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.data.db.TransactionSearchContent
import aam.netstat.internal.data.db.TransactionTagEntity
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.data.db.toFrameRecord
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.protocol.isEventStream
import aam.netstat.internal.ui.list.FilterState
import androidx.annotation.RestrictTo
import androidx.paging.PagingSource
import androidx.sqlite.db.SimpleSQLiteQuery
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class TransactionRepository @Inject internal constructor(
    private val db: NetstatDatabase,
    private val bodyStorage: BodyStorage,
    private val config: NetstatConfig,
    moshi: Moshi,
) {
    internal val dao get() = db.transactionDao()

    /** Frame buffer factory for the WebSocket capture path, so [dao] itself stays internal. */
    fun newWebSocketFrameBuffer(scope: kotlinx.coroutines.CoroutineScope): WebSocketFrameBuffer =
        WebSocketFrameBuffer(dao, scope)

    /**
     * Recorder for one `text/event-stream` response. Open it before saving the transaction — its
     * [StreamRecorder.bodyRef] is the file the row must point at, and the stream can start
     * producing before the insert completes.
     */
    fun newStreamRecorder(
        scope: kotlinx.coroutines.CoroutineScope,
        maxBytes: Long = Long.MAX_VALUE,
    ): StreamRecorder = StreamRecorder(dao, scope, bodyStorage.openAppend(maxBytes))

    private val headersAdapter: JsonAdapter<Map<String, List<String>>> = moshi.adapter(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )

    suspend fun saveInProgressTransaction(request: NetstatRequest): Long {
        val graphQl = inspectGraphQlRequest(request)

        val transactionId = dao.insertEntry(
            EntryEntity(
                type = EntryType.HTTP,
                timestamp = System.currentTimeMillis(),
                status = "in_progress",
                sessionId = NetstatSession.id,
                kind = graphQl?.let { TransactionKind.GRAPHQL },
            )
        )

        dao.insertHttpRequest(requestEntity(transactionId, request, graphQl))

        return transactionId
    }

    /**
     * The `http_requests` row, with whatever the GraphQL inspection found folded in. Null [graphQl]
     * leaves every GraphQL column null, which is how a plain HTTP request stays plain.
     */
    private fun requestEntity(
        transactionId: Long,
        request: NetstatRequest,
        graphQl: GraphQlParser.Request?,
    ): HttpRequestEntity {
        val uri = URI(request.url)
        return HttpRequestEntity(
            transactionId = transactionId,
            method = request.method,
            url = request.url,
            host = uri.host ?: "",
            path = uri.path ?: "",
            scheme = uri.scheme ?: "",
            headers = serializeHeaders(request.headers),
            bodyRef = request.bodyRef,
            bodyPreview = request.bodyPreview,
            contentType = request.contentType,
            size = request.bodySize,
            gqlOperation = graphQl?.operationType,
            gqlOperationName = graphQl?.operationName,
            gqlVariableCount = graphQl?.variables?.size,
            gqlPersisted = graphQl?.persisted ?: false,
        )
    }

    /**
     * Reads the stored request body back to see whether it is a GraphQL envelope. Guarded by
     * [GraphQlParser.mayBeGraphQl] so an ordinary request never pays for the read, and returns null
     * whenever the body is gone or unreadable — the transaction then stays plain HTTP instead of
     * being labelled on a partial answer.
     */
    private fun inspectGraphQlRequest(request: NetstatRequest): GraphQlParser.Request? {
        if (!GraphQlParser.mayBeGraphQl(request.method, request.contentType, request.bodySize)) return null
        val bytes = request.bodyRef?.let { bodyStorage.readBytes(it) }
            ?: request.bodyPreview?.toByteArray(Charsets.UTF_8)
            ?: return null
        return GraphQlParser.parseRequest(request.contentType, bytes)
    }

    /**
     * The `errors` array of a GraphQL response. Only consulted for a request that already parsed as
     * GraphQL — an ordinary JSON API that happens to answer with a top-level `errors` key is not a
     * GraphQL operation and must not be counted as one.
     */
    private fun inspectGraphQlErrors(response: NetstatResponse): List<GraphQlParser.Error>? {
        if (response.bodySize <= 0 || response.bodySize > GraphQlParser.MAX_INSPECT_BYTES) return null
        if (!response.contentType.orEmpty().contains("json", ignoreCase = true)) return null
        val bytes = response.bodyRef?.let { bodyStorage.readBytes(it) } ?: return null
        return GraphQlParser.parseErrors(bytes)
    }

    /** The GraphQL / SSE columns of a response row, derived once and applied by both save paths. */
    private class ResponseProtocol(
        val kind: String?,
        val errorCount: Int?,
        val errorCode: String?,
        val errors: String?,
    )

    private fun inspectResponse(
        response: NetstatResponse,
        graphQl: GraphQlParser.Request?,
    ): ResponseProtocol {
        if (isEventStream(response.contentType)) {
            return ResponseProtocol(TransactionKind.SSE, null, null, null)
        }
        if (graphQl == null) return ResponseProtocol(null, null, null, null)
        val errors = inspectGraphQlErrors(response)
        return ResponseProtocol(
            kind = TransactionKind.GRAPHQL,
            errorCount = errors?.size,
            errorCode = errors?.firstOrNull()?.code,
            errors = errors?.takeIf { it.isNotEmpty() }?.let { list ->
                GraphQlErrorSerializer.serialize(
                    list.map { GraphQlErrorCapture(it.message, it.code, it.path, it.location) }
                )
            },
        )
    }

    suspend fun completeHttpTransaction(
        transactionId: Long,
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        httpProtocol: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
        certificateChain: String? = null,
        timings: PhaseTimingResult? = null,
        pinning: PinningCapture? = null,
    ) {
        val requestHeaders = serializeHeaders(request.headers)
        val responseHeaders = serializeHeaders(response.headers)
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }

        val protocol = inspectResponse(response, inspectGraphQlRequest(request))

        dao.updateStatus(transactionId, status)
        protocol.kind?.let { dao.setKindIfUnset(transactionId, it) }
        if (errorType != null) {
            dao.updateError(transactionId, errorType, errorMessage)
        }

        dao.insertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = response.code,
                headers = responseHeaders,
                bodyRef = response.bodyRef,
                bodyPreview = response.bodyPreview,
                contentType = response.contentType,
                size = response.bodySize,
                durationMs = response.durationMs,
                tlsVersion = tlsVersion,
                cipherSuite = cipherSuite,
                httpProtocol = httpProtocol,
                certificateChain = certificateChain,
                pinning = pinning?.let { PinningSerializer.serialize(it) },
                gqlErrorCount = protocol.errorCount,
                gqlErrorCode = protocol.errorCode,
                gqlErrors = protocol.errors,
            )
        )

        saveTiming(transactionId, timings, errorType)

        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }

        dao.insertSearchContent(
            searchContent(transactionId, request, response)
        )
    }

    /**
     * What the list's free-text search matches against (1h).
     *
     * Bodies go in whole or not at all, decided by `maxSearchableBodySize`. Reading the stored file
     * back costs an open per capture, but only for bodies already known to be under the limit — and
     * it is what makes a match past the old 8 KB preview boundary findable at all.
     */
    private fun searchContent(
        transactionId: Long,
        request: NetstatRequest,
        response: NetstatResponse,
    ): TransactionSearchContent {
        val requestBody = searchableBody(request.bodyRef, request.bodySize)
        val responseBody = searchableBody(response.bodyRef, response.bodySize)
        return TransactionSearchContent(
            transactionId = transactionId,
            requestBody = requestBody.orEmpty(),
            responseBody = responseBody.orEmpty(),
            omittedBodies = listOf(
                request.bodySize to requestBody,
                response.bodySize to responseBody,
            ).count { (size, text) -> size > 0 && text == null },
        )
    }

    /** The body as searchable text, or null when it was too large to be worth searching. */
    private fun searchableBody(bodyRef: String?, size: Long): String? {
        if (size <= 0) return ""
        if (size > config.maxSearchableBodySize) return null
        val bytes = bodyRef?.let { bodyStorage.readBytes(it) } ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    /** Persists per-phase timing when the event listener captured any, or a failure phase. */
    private suspend fun saveTiming(transactionId: Long, timings: PhaseTimingResult?, errorType: String?) {
        if (timings == null) return
        val failedPhase = if (errorType != null) timings.lastPhase else null
        val hasData = timings.dnsMs != null || timings.tcpMs != null || timings.tlsMs != null ||
            timings.ttfbMs != null || timings.transferMs != null || failedPhase != null
        if (!hasData) return
        dao.insertTiming(
            TransactionTimingEntity(
                transactionId = transactionId,
                dnsMs = timings.dnsMs,
                tcpMs = timings.tcpMs,
                tlsMs = timings.tlsMs,
                ttfbMs = timings.ttfbMs,
                transferMs = timings.transferMs,
                failedPhase = failedPhase,
            )
        )
    }

    suspend fun saveHttpTransaction(
        request: NetstatRequest,
        response: NetstatResponse,
        tags: List<String>,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        httpProtocol: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
        certificateChain: String? = null,
        timings: PhaseTimingResult? = null,
        pinning: PinningCapture? = null,
    ): Long {
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }
        val graphQl = inspectGraphQlRequest(request)
        val protocol = inspectResponse(response, graphQl)

        val transactionId = dao.insertEntry(
            EntryEntity(
                type = EntryType.HTTP,
                timestamp = System.currentTimeMillis(),
                status = status,
                // Terminal on arrival unless it is a stream, which stays live until its last byte.
                sessionId = NetstatSession.id,
                errorType = errorType,
                errorMessage = errorMessage,
                kind = protocol.kind,
            )
        )

        val requestHeaders = serializeHeaders(request.headers)
        val responseHeaders = serializeHeaders(response.headers)

        dao.insertHttpRequest(requestEntity(transactionId, request, graphQl))

        dao.insertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = response.code,
                headers = responseHeaders,
                bodyRef = response.bodyRef,
                bodyPreview = response.bodyPreview,
                contentType = response.contentType,
                size = response.bodySize,
                durationMs = response.durationMs,
                tlsVersion = tlsVersion,
                cipherSuite = cipherSuite,
                httpProtocol = httpProtocol,
                certificateChain = certificateChain,
                pinning = pinning?.let { PinningSerializer.serialize(it) },
                gqlErrorCount = protocol.errorCount,
                gqlErrorCode = protocol.errorCode,
                gqlErrors = protocol.errors,
            )
        )

        saveTiming(transactionId, timings, errorType)

        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }

        dao.insertSearchContent(
            searchContent(transactionId, request, response)
        )

        return transactionId
    }

    internal fun getFilteredTransactionsPaged(filterState: FilterState): PagingSource<Int, FeedRow> {
        filterState.searchQuery?.takeIf { it.isNotBlank() }?.let { query ->
            val (sql, args) = buildSearchQuery(query)
            return dao.getFilteredEntriesPaged(SimpleSQLiteQuery(sql, args.toTypedArray()))
        }
        if (filterState.isDefault()) return dao.getEntriesPaged()
        val (sql, args) = buildFilterQuery(filterState)
        return dao.getFilteredEntriesPaged(SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    internal fun getTransactionDetail(id: Long): Flow<TransactionDetail?> {
        return combine(
            dao.getEntryById(id),
            dao.getHttpRequest(id),
            dao.getHttpResponse(id),
            dao.getTags(id),
            dao.getTiming(id),
        ) { transaction, request, response, tags, timing ->
            transaction?.let {
                TransactionDetail(it, request, response, tags, timing)
            }
        }
    }

    internal suspend fun clearAll() {
        dao.deleteAll()
        bodyStorage.deleteAll()
    }

    /**
     * Removes one transaction: every child row cascades, and the stored body files are dropped
     * explicitly — those are the only thing the foreign keys cannot reach. The refs are read before
     * the delete, because afterwards there is nothing left to name them, and they include the
     * sub-entries' own bodies: a frame that outgrew its preview has a file too.
     */
    internal suspend fun deleteTransaction(id: Long) {
        val refs = dao.getBodyRefs(id)
        dao.deleteEntry(id)
        refs.forEach { bodyStorage.delete(it) }
    }

    /** Same contract as [deleteTransaction], across everything past the retention cutoff. */
    internal suspend fun deleteOlderThan(period: RetentionPeriod) {
        val cutoff = System.currentTimeMillis() - when (period) {
            RetentionPeriod.ONE_HOUR -> 3_600_000L
            RetentionPeriod.SIX_HOURS -> 21_600_000L
            RetentionPeriod.ONE_DAY -> 86_400_000L
            RetentionPeriod.ONE_WEEK -> 604_800_000L
            RetentionPeriod.FOREVER -> return
        }
        val refs = dao.getBodyRefsOlderThan(cutoff)
        dao.deleteOlderThan(cutoff)
        refs.forEach { bodyStorage.delete(it) }
    }

    /**
     * Drops body files nothing points at any more. See [BodyStorage.pruneOrphans] for what leaves
     * them behind; [startedAt] is the moment this process began capturing, so a body still being
     * written is never mistaken for one whose row never arrived.
     */
    internal suspend fun pruneOrphanBodies(startedAt: Long): Int =
        bodyStorage.pruneOrphans(dao.getAllBodyRefs().toSet(), startedAt)

    /**
     * Closes out everything a previous run left running — see [NetstatSession] for why that is the
     * same thing as "everything stamped with another session".
     *
     * Nothing writes a terminal state at shutdown, because there is no callback that reliably
     * arrives before a process is killed. Startup is the one moment when the abandoned rows can be
     * named exactly, so this is the only place they are closed.
     *
     * @return how many rows were reconciled.
     */
    internal suspend fun reconcileInterrupted(): Int {
        val session = NetstatSession.id
        return dao.markInterruptedTransactions(session) +
            dao.markInterruptedConnections(session) +
            dao.markInterruptedStreams(session, TransactionKind.SSE)
    }

    suspend fun getTransactionCount(): Int = dao.getTransactionCount()

    suspend fun getErrorCount(): Int = dao.getErrorCount()

    internal fun observeTransactionCount(): Flow<Int> = dao.observeTransactionCount()

    internal fun observeErrorCount(): Flow<Int> = dao.observeErrorCount()

    internal fun getAllTags(): Flow<List<String>> = dao.getAllTags()

    internal suspend fun addTag(transactionId: Long, tag: String) {
        dao.insertTag(TransactionTagEntity(transactionId, tag))
    }

    internal suspend fun removeTag(transactionId: Long, tag: String) {
        dao.deleteTag(transactionId, tag)
    }

    /**
     * Moves a still-running connection to a non-terminal [status] ("open", "closing"). A row that
     * already reached "closed" or "failed" is left alone — the terminal state of a connection is
     * final, and a stale update must not put a failed socket back on screen as a live one.
     */
    suspend fun updateTransactionStatusIfLive(transactionId: Long, status: String) {
        dao.updateStatusIfLive(transactionId, status)
    }

    suspend fun updateTransactionError(transactionId: Long, errorType: String?, errorMessage: String?) {
        dao.updateError(transactionId, errorType, errorMessage)
    }

    internal fun getBodyFile(ref: String) = bodyStorage.read(ref)

    internal fun getBodyBytes(ref: String) = bodyStorage.readBytes(ref)

    // WebSocket methods

    /**
     * Creates the row for a socket whose handshake is still in flight: status "connecting", the
     * request half only, no `http_responses` row at all — a connection that never got a response
     * must not be represented by a fake one. Designs 2s ("Connecting") and 2t ("Failed") render
     * from exactly this state.
     *
     * Complete it with [completeWebSocketHandshake] once the handshake response arrives, or close
     * it with [closeTransaction] when it fails first.
     */
    suspend fun saveWebSocketConnecting(
        url: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
    ): Long {
        val uri = URI(url)
        val transactionId = dao.insertEntry(
            EntryEntity(
                type = EntryType.WEBSOCKET,
                timestamp = System.currentTimeMillis(),
                status = "connecting",
                sessionId = NetstatSession.id,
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
                headers = serializeHeaders(requestHeaders),
                bodyRef = null,
                bodyPreview = null,
                contentType = null,
                size = 0L,
            )
        )
        if (tags.isNotEmpty()) {
            dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
        }
        return transactionId
    }

    /**
     * Records the handshake response of a socket created by [saveWebSocketConnecting]. Does not
     * touch the transaction's status — the caller decides whether the socket is now "open" (via
     * [updateTransactionStatusIfLive]) or failed with a response in hand (via [closeTransaction]).
     * Safe to call twice; the response row is replaced.
     */
    suspend fun completeWebSocketHandshake(
        transactionId: Long,
        responseCode: Int,
        responseHeaders: Map<String, List<String>>,
        durationMs: Long = 0L,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        httpProtocol: String? = null,
        certificateChain: String? = null,
        pinning: PinningCapture? = null,
    ) {
        dao.upsertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = responseCode,
                headers = serializeHeaders(responseHeaders),
                bodyRef = null,
                bodyPreview = null,
                contentType = null,
                size = 0L,
                durationMs = durationMs,
                tlsVersion = tlsVersion,
                cipherSuite = cipherSuite,
                httpProtocol = httpProtocol,
                certificateChain = certificateChain,
                pinning = pinning?.let { PinningSerializer.serialize(it) },
            )
        )
    }

    /**
     * One-shot create-and-complete for a socket already known to be open (the pre-existing
     * capture path and manual captures). Equivalent to [saveWebSocketConnecting] followed by
     * [completeWebSocketHandshake]; the row is left in status "connecting" exactly as before.
     */
    suspend fun saveWebSocketTransaction(
        url: String,
        requestHeaders: Map<String, List<String>>,
        responseCode: Int,
        responseHeaders: Map<String, List<String>>,
        tags: List<String>,
    ): Long {
        val transactionId = saveWebSocketConnecting(url, requestHeaders, tags)
        completeWebSocketHandshake(transactionId, responseCode, responseHeaders)
        return transactionId
    }

    /** Records when a connection ended, without changing its status. */
    suspend fun updateTransactionClosedAt(transactionId: Long, closedAt: Long?) {
        dao.updateClosedAt(transactionId, closedAt)
    }

    /**
     * Terminal transition of a connection — final [status] ("closed" / "failed") plus the moment
     * it ended, written together so the lifecycle row never shows a status without its timestamp.
     */
    suspend fun closeTransaction(
        transactionId: Long,
        status: String,
        closedAt: Long = System.currentTimeMillis(),
    ) {
        dao.updateClosed(transactionId, status, closedAt)
    }

    
    internal fun getWebSocketFrames(transactionId: Long): Flow<List<WebSocketFrameRecord>> =
        dao.getFrames(transactionId).map { frames -> frames.map { it.toFrameRecord() } }

    /** One frame, for its own screen (1n). Null once it has been cleared. */
    internal fun getWebSocketFrame(frameId: Long): Flow<WebSocketFrameRecord?> =
        dao.getEntry(frameId).map { it?.takeIf { e -> e.type == EntryType.WS_FRAME }?.toFrameRecord() }

    internal fun getWebSocketStats(transactionId: Long): Flow<List<WebSocketDirectionStats>> =
        dao.getWebSocketStats(transactionId)

    // Server-sent events (3j / 3L / 3m)

    /** Distinct `event:` names of a stream — the options of 3L's "Event ▾" menu. */
    internal fun getStreamEventNames(transactionId: Long): Flow<List<String>> =
        dao.getStreamEventNames(transactionId)

    /** Distinct graphql-ws message types on a socket — the options of 3k's "Message ▾" menu. */
    internal fun getSocketMessageTypes(transactionId: Long): Flow<List<String>> =
        dao.getSocketMessageTypes(transactionId)

    /**
     * The header's counts, measured through [filterState] so they describe the list on screen
     * rather than the whole capture (1b / 3c / 3j).
     */
    internal fun observeFeedStats(filterState: FilterState): Flow<FeedStats> {
        val (sql, args) = buildStatsQuery(filterState)
        return dao.observeFeedStats(SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    /** Bodies left out of the search index because they exceeded the configured limit. */
    internal fun observeOmittedBodies(): Flow<Int> = dao.observeOmittedBodies()

    /** Protocols this capture has seen — which of the "GraphQL" / "SSE" chips exist at all. */
    internal fun observeCapturedKinds(): Flow<List<String>> = dao.observeCapturedKinds()

    /**
     * Every header number in one pass over the transactions the filter selects.
     *
     * Deliberately does not join `transaction_tags`: the tag filters are `EXISTS` subqueries, so
     * there is no row fan-out and `COUNT(*)` counts transactions rather than tag pairs.
     */
    private fun buildStatsQuery(filter: FilterState): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val conditions = httpConditions(filter, args)
        val sql = StringBuilder(
            """
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN resp.statusCode >= 400 OR e.status = 'failed' THEN 1 ELSE 0 END), 0) AS errors,
                   COALESCE(SUM(CASE WHEN e.kind IN ('graphql', 'graphql-ws') THEN 1 ELSE 0 END), 0) AS operations,
                   COALESCE(SUM(CASE WHEN resp.gqlErrorCount > 0 THEN 1 ELSE 0 END), 0) AS operationErrors,
                   COALESCE(SUM(CASE WHEN e.kind = 'sse' THEN 1 ELSE 0 END), 0) AS streams,
                   COALESCE(SUM(CASE WHEN e.kind = 'sse' AND e.closedAt IS NULL AND e.status != 'failed' THEN 1 ELSE 0 END), 0) AS liveStreams
            FROM entries e
            LEFT JOIN entries p ON p.id = e.parentId
            LEFT JOIN http_requests req ON req.transactionId = e.id
            LEFT JOIN http_responses resp ON resp.transactionId = e.id
            """.trimIndent()
        )
        // Counts describe transactions; a frame is not a request, an operation or a stream.
        sql.append(" WHERE e.parentId IS NULL")
        if (conditions.isNotEmpty()) {
            sql.append(" AND ")
            sql.append(conditions.joinToString(" AND "))
        }
        return sql.toString() to args
    }

    /** Distinct GraphQL operation names, for 3c's "Operation ▾" menu. */
    internal fun getOperationNames(): Flow<List<String>> = dao.getOperationNames()

    // Batch queries for export

    internal suspend fun getTransactionDetails(ids: List<Long>): List<TransactionDetail> {
        if (ids.isEmpty()) return emptyList()
        val transactions = dao.getEntriesById(ids)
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

    internal suspend fun getFilteredTransactionIds(filterState: FilterState): List<Long> {
        if (filterState.searchQuery != null) {
            // For search, use a simpler approach
            return emptyList() // FTS batch not needed for MVP
        }
        if (filterState.isDefault()) {
            return dao.getEntriesById(emptyList()).map { it.id } // empty returns all? No.
        }
        val (sql, args) = buildFilterIdQuery(filterState)
        return dao.getFilteredTransactionIds(
            SimpleSQLiteQuery(sql, args.toTypedArray())
        ).map { it.id }
    }

    internal suspend fun getAllTransactionIds(): List<Long> {
        return dao.getAllTransactionIds()
    }

    /** Count of transactions matching the current filter/search — drives the "Show N results"
     *  CTA (1g) and the search result count (1h). */
    internal suspend fun countMatching(filterState: FilterState): Int {
        filterState.searchQuery?.takeIf { it.isNotBlank() }?.let { query ->
            val (sql, args) = buildSearchQuery(query)
            return dao.rawCount(SimpleSQLiteQuery("SELECT COUNT(*) FROM ($sql)", args.toTypedArray()))
        }
        // Counted off the same query the list pages through, so the number is rows-you-will-see.
        // Counting transactions instead would undercount every feed carrying frames or stream
        // events — which, unscoped, is most of them.
        val (sql, args) = buildFilterQuery(filterState)
        return dao.rawCount(SimpleSQLiteQuery("SELECT COUNT(*) FROM ($sql)", args.toTypedArray()))
    }

    /**
     * Where a search result actually matched, when that is not visible on its card (1h).
     *
     * A row can be in the results because of its URL — which the card already highlights — or
     * because of a header or a body, which it does not show at all. Unexplained, those rows read as
     * false positives. This names the field and quotes the hit, so every result carries its reason.
     *
     * Null means the match is already on the card and needs no explanation.
     */
    internal suspend fun searchMatch(transactionId: Long, query: String): SearchMatch? =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext null
            val cursor = db.query(
                SimpleSQLiteQuery(
                    """
                    SELECT req.url, sc.responseBody, sc.requestBody, resp.headers, req.headers,
                           req.path, req.host, req.method
                    FROM transaction_search_content sc
                    LEFT JOIN http_requests req ON req.transactionId = sc.transactionId
                    LEFT JOIN http_responses resp ON resp.transactionId = sc.transactionId
                    WHERE sc.transactionId = ?
                    """.trimIndent(),
                    arrayOf<Any>(transactionId),
                )
            )
            cursor.use {
                if (!it.moveToFirst()) return@withContext null
                // Compared against what the card actually draws — its path, host and method badge.
                // Not against the whole URL: a hit in the query string is in `url` and nowhere on
                // the card, and calling that self-evident is how it would go unexplained.
                val onCard = listOf(it.getString(5), it.getString(6), it.getString(7))
                    .any { field -> field?.contains(query, ignoreCase = true) == true }
                if (onCard) return@withContext null
                excerptAround(it.getString(1), query)?.let { e -> return@withContext SearchMatch("response body", e) }
                excerptAround(it.getString(2), query)?.let { e -> return@withContext SearchMatch("request body", e) }
                headerMatch(it.getString(3), query)?.let { e -> return@withContext SearchMatch("response header", e) }
                headerMatch(it.getString(4), query)?.let { e -> return@withContext SearchMatch("request header", e) }
                // Left over: the query string, which `url` carries and the card's path does not.
                excerptAround(it.getString(0), query)?.let { e -> return@withContext SearchMatch("URL", e) }
                null
            }
        }

    /**
     * `authorization: Bearer …` — the one header that matched, rendered as it reads on the headers
     * screen. Excerpting the stored JSON instead would surface `{"authorization":["Bearer` , which
     * says less and looks like a bug.
     */
    private fun headerMatch(headersJson: String?, query: String): String? {
        if (headersJson.isNullOrBlank()) return null
        val headers = runCatching { HeaderParser.parse(headersJson) }.getOrNull() ?: return null
        val hit = headers.firstOrNull { (name, values) ->
            name.contains(query, ignoreCase = true) || values.any { it.contains(query, ignoreCase = true) }
        } ?: return null
        return "${hit.first}: ${hit.second.joinToString(", ")}"
    }

    /** `…{"user":{"name":"Ada"…` — [query] with up to 24/40 characters of surrounding context. */
    private fun excerptAround(text: String?, query: String): String? {
        if (text.isNullOrBlank()) return null
        val index = text.indexOf(query, ignoreCase = true)
        if (index < 0) return null
        val start = (index - 24).coerceAtLeast(0)
        val end = (index + query.length + 40).coerceAtMost(text.length)
        return buildString {
            if (start > 0) append('…')
            append(text.substring(start, end).replace('\n', ' ').replace('\r', ' '))
            if (end < text.length) append('…')
        }
    }

    /**
     * Free-text search (1h): a substring scan of the URL, the method and the stored header / body
     * previews.
     *
     * Substring, not token prefix — what gets typed here is a fragment of an id, a header value or
     * a JSON key, and an index that only matched whole words would quietly miss most of them. The
     * cost of scanning is paid once per settled query rather than once per keystroke, because the
     * field is debounced before it reaches this.
     *
     * Transactions only: a frame's payload is searched from its own connection's screen.
     */
    private fun buildSearchQuery(query: String): Pair<String, List<Any>> {
        val like = "%$query%"
        val args = List(8) { like }
        val sql = buildString {
            append("SELECT ").append(FEED_COLUMNS).append(' ').append(FEED_FROM)
            append(" LEFT JOIN transaction_search_content sc ON sc.transactionId = e.id")
            append(" WHERE e.parentId IS NULL AND (")
            append("req.url LIKE ? OR req.host LIKE ? OR req.path LIKE ? OR req.method LIKE ?")
            append(" OR req.headers LIKE ? OR resp.headers LIKE ?")
            append(" OR sc.requestBody LIKE ? OR sc.responseBody LIKE ?)")
            append(" GROUP BY e.id ORDER BY e.timestamp DESC")
        }
        return sql to args
    }


    /**
     * OR-combined SQL fragment for the multi-select status buckets (filters sheet 1g).
     * Uses only literals (no bind args). Returns null when no buckets are selected.
     */
    private fun statusBucketCondition(filter: FilterState): String? {
        if (filter.statusBuckets.isEmpty()) return null
        val ors = filter.statusBuckets.mapNotNull { bucket ->
            when (bucket) {
                "2xx" -> "resp.statusCode BETWEEN 200 AND 299"
                "3xx" -> "resp.statusCode BETWEEN 300 AND 399"
                "4xx" -> "resp.statusCode BETWEEN 400 AND 499"
                "5xx" -> "resp.statusCode BETWEEN 500 AND 599"
                "failed" -> "e.status = 'failed'"
                else -> null
            }
        }
        if (ors.isEmpty()) return null
        return "(" + ors.joinToString(" OR ") + ")"
    }

    /**
     * Ids of the transactions the filter selects — what "export the current filter" exports.
     *
     * Shares [httpConditions] with the list and the header rather than re-listing them: the copy
     * this replaced had quietly fallen behind on duration, size, content type, time range and
     * excluded tags, so an export could carry rows the list on screen did not show.
     */
    private fun buildFilterIdQuery(filter: FilterState): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val conditions = httpConditions(filter, args)
        val sql = buildString {
            append("SELECT e.* FROM entries e")
            append(" LEFT JOIN entries p ON p.id = e.parentId")
            append(" LEFT JOIN http_requests req ON req.transactionId = e.id")
            append(" LEFT JOIN http_responses resp ON resp.transactionId = e.id")
            append(" WHERE e.parentId IS NULL")
            if (conditions.isNotEmpty()) append(" AND ").append(conditions.joinToString(" AND "))
            append(" ORDER BY e.timestamp DESC")
        }
        return sql to args
    }

    private fun serializeHeaders(headers: Map<String, List<String>>): String {
        return headersAdapter.toJson(headers)
    }

    /**
     * Every condition an HTTP transaction can be judged by, in one place.
     *
     * The list query and the header's counts have to agree on what the filter means — when they
     * drifted apart the header kept reporting the whole capture while the feed showed a slice of
     * it. Appends bind arguments to [args] in emission order, which is the order SQLite reads them.
     */
    private fun httpConditions(filter: FilterState, args: MutableList<Any>): List<String> {
        val conditions = mutableListOf<String>()
        filter.protocol?.let {
            conditions.add("e.type = ?")
            args.add(it)
        }
        // "GraphQL" (3c) covers both transports it runs over; "SSE" (3j) is a single kind.
        filter.kind?.let { kind ->
            if (kind == TransactionKind.GRAPHQL) {
                conditions.add("$KIND_EXPR IN (?, ?)")
                args.add(TransactionKind.GRAPHQL)
                args.add(TransactionKind.GRAPHQL_WS)
            } else {
                conditions.add("$KIND_EXPR = ?")
                args.add(kind)
            }
        }
        filter.operationName?.let {
            conditions.add("req.gqlOperationName = ?")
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
        statusBucketCondition(filter)?.let { conditions.add(it) }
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
            if (it) conditions.add("(resp.statusCode >= 400 OR e.status = 'failed')")
            else conditions.add("(resp.statusCode IS NULL OR resp.statusCode < 400) AND e.status != 'failed'")
        }
        filter.timeRange?.let { range ->
            conditions.add("e.timestamp >= ? AND e.timestamp <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        filter.includeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = e.id AND tt2.tag IN ($placeholders))")
            args.addAll(tags)
        }
        filter.excludeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("NOT EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = e.id AND tt2.tag IN ($placeholders))")
            args.addAll(tags)
        }
        return conditions
    }

    /**
     * The feed, narrowed.
     *
     * One SELECT over one table — no `UNION ALL`, no three column lists to keep aligned. Most of
     * what used to be special-casing is now a consequence of the join: a sub-entry has no response
     * row, so a status or duration filter drops it without a word; it shares its connection's
     * request row, so a host or path filter keeps it alongside the transaction it belongs to.
     */
    private fun buildFilterQuery(filter: FilterState): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val conditions = httpConditions(filter, args).toMutableList()

        // Scoped to one connection (3i/3k/3L): its entries replace the feed, and it does not.
        val scopeId = filter.scopeId
        if (scopeId != null) {
            conditions.add("e.parentId = ?")
            args.add(scopeId)
        } else if (filter.isScoped()) {
            // A sub-entry filter with no connection named still means "sub-entries only".
            conditions.add("e.parentId IS NOT NULL")
        }
        filter.frameDirection?.let { conditions.add("e.status = ?"); args.add(it) }
        filter.frameTypes.takeIf { it.isNotEmpty() }?.let { types ->
            conditions.add("e.subtype IN (${types.joinToString(",") { "?" }})")
            args.addAll(types)
        }
        filter.messageTypes.takeIf { it.isNotEmpty() }?.let { types ->
            conditions.add("e.gqlType IN (${types.joinToString(",") { "?" }})")
            args.addAll(types)
        }
        filter.eventNames.takeIf { it.isNotEmpty() }?.let { names ->
            conditions.add("e.eventName IN (${names.joinToString(",") { "?" }})")
            args.addAll(names)
        }

        val sql = buildString {
            append("SELECT ").append(FEED_COLUMNS).append(' ').append(FEED_FROM)
            if (conditions.isNotEmpty()) {
                append(" WHERE ").append(conditions.joinToString(" AND "))
            }
            append(" GROUP BY e.id ORDER BY e.timestamp DESC")
        }
        return sql to args
    }

}
