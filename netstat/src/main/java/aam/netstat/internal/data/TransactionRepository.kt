package aam.netstat.internal.data

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.api.RetentionPeriod
import aam.netstat.internal.NetstatSession
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.ConnectionMessageSummary
import aam.netstat.internal.data.db.ConnectionProtocol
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
import aam.netstat.internal.data.db.PROTOCOL_EXPR
import aam.netstat.internal.data.db.RateTick
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.data.db.PinningSerializer
import aam.netstat.internal.data.db.SEARCHABLE_SUB_ENTRY
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.excerptAround
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.data.db.TransactionSearchContent
import aam.netstat.internal.data.db.TransactionTagEntity
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.data.db.toFrameRecord
import aam.netstat.internal.export.HeaderParser
import aam.netstat.api.LabeledConnection
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.ui.list.FilterState
import aam.netstat.internal.ui.list.narrowsRows
import androidx.annotation.RestrictTo
import androidx.paging.PagingSource
import androidx.sqlite.db.SimpleSQLiteQuery
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class TransactionRepository @Inject internal constructor(
    private val db: NetstatDatabase,
    private val bodyStorage: BodyStorage,
    private val config: NetstatConfig,
    moshi: Moshi,
) {
    internal val dao get() = db.transactionDao()

    private val redactor = Redactor(config)

    /** Told after every write that adds to the capture; the storage limit listens. Cheap, never throws. */
    internal var onStored: () -> Unit = {}

    /**
     * Starts recording one connection: its row is the first thing the recorder writes, as
     * "connecting" (queued at once, inserted by the recorder's writer), and every call on the
     * returned recorder is written after it, in the order it was made. [startedAt] is the moment
     * the connection was opened, taken on the caller's thread.
     */
    public fun openConnection(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
        scope: kotlinx.coroutines.CoroutineScope,
        startedAt: Long = System.currentTimeMillis(),
    ): ConnectionRecorder = ConnectionRecorder(
        dao = dao,
        bodyStorage = bodyStorage,
        scope = scope,
        protocol = protocol,
        insertRow = { saveConnectionConnecting(url, protocol, requestHeaders, tags, startedAt) },
        maxPayloadBytes = config.maxBodySize,
        connection = LabeledConnection(url, protocol, requestHeaders),
        labelers = config.messageLabelers,
        redactor = redactor,
        onStored = { onStored() },
    )

    private val headersAdapter: JsonAdapter<Map<String, List<String>>> = moshi.adapter(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )

    public suspend fun saveInProgressTransaction(request: NetstatRequest): Long {
        val kept = redacted(request)
        val graphQl = inspectGraphQlRequest(kept)

        // Both rows or neither: an entry without its request is a blank line in the feed that
        // nothing will ever finish.
        return db.withTransaction {
            val transactionId = dao.insertEntry(
                EntryEntity(
                    type = EntryType.HTTP,
                    timestamp = System.currentTimeMillis(),
                    status = "in_progress",
                    sessionId = NetstatSession.id,
                    process = NetstatSession.processName,
                    kind = graphQl?.let { TransactionKind.GRAPHQL },
                )
            )
            dao.insertHttpRequest(requestEntity(transactionId, kept, graphQl))
            transactionId
        }
    }

    /** [request] as it may be stored. Its body file, if anything in it is to be hidden, is rewritten. */
    private fun redacted(request: NetstatRequest): NetstatRequest {
        val body = redactedBody(request.bodyRef, request.bodySize, request.bodyPreview, request.contentType)
        return NetstatRequest(
            method = request.method,
            url = redactor.url(request.url),
            headers = request.headers,
            bodyRef = body.ref,
            bodySize = body.size,
            bodyPreview = body.preview,
            contentType = request.contentType,
            bodyTruncated = request.bodyTruncated,
            bodyFullSize = request.bodyFullSize,
            bodyOmitted = request.bodyOmitted,
        )
    }

    /** As for a request. */
    private fun redacted(response: NetstatResponse): NetstatResponse {
        val body = redactedBody(response.bodyRef, response.bodySize, response.bodyPreview, response.contentType)
        return NetstatResponse(
            code = response.code,
            headers = response.headers,
            bodyRef = body.ref,
            bodySize = body.size,
            bodyPreview = body.preview,
            contentType = response.contentType,
            durationMs = response.durationMs,
            bodyTruncated = response.bodyTruncated,
            bodyFullSize = response.bodyFullSize,
        )
    }

    private class KeptBody(val ref: String?, val size: Long, val preview: String?)

    private fun redactedBody(ref: String?, size: Long, preview: String?, contentType: String?): KeptBody {
        val same = KeptBody(ref, size, preview)
        if (!redactor.redactsBodies || ref == null) return same
        return try {
            val bytes = bodyStorage.readBytes(ref) ?: return same
            val hidden = redactor.body(bytes, contentType) ?: return same
            bodyStorage.replace(ref, hidden)
            KeptBody(ref, hidden.size.toLong(), BodyStorage.extractPreview(hidden))
        } catch (_: Exception) {
            // Asked to hide something and could not: keep nothing rather than the secret.
            bodyStorage.delete(ref)
            KeptBody(null, 0L, null)
        }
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
        val address = ConnectionAddress.ofRequest(request.url)
        return HttpRequestEntity(
            transactionId = transactionId,
            method = request.method,
            url = request.url,
            host = address.host,
            path = address.path,
            scheme = address.scheme,
            headers = serializeHeaders(request.headers),
            bodyRef = request.bodyRef,
            bodyPreview = request.bodyPreview,
            contentType = request.contentType,
            size = request.bodySize,
            gqlOperation = graphQl?.operationType,
            gqlOperationName = graphQl?.operationName,
            gqlVariableCount = graphQl?.variables?.size,
            gqlPersisted = graphQl?.persisted ?: false,
            truncated = request.bodyTruncated,
            fullSize = request.bodyFullSize,
            bodyOmitted = request.bodyOmitted,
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
    private fun inspectGraphQlErrors(response: NetstatResponse): GraphQlParser.Outcome? {
        if (response.bodySize <= 0 || response.bodySize > GraphQlParser.MAX_INSPECT_BYTES) return null
        if (!response.contentType.orEmpty().contains("json", ignoreCase = true)) return null
        val bytes = response.bodyRef?.let { bodyStorage.readBytes(it) } ?: return null
        return GraphQlParser.parseOutcome(bytes)
    }

    /** The GraphQL columns of a response row, derived once and applied by both save paths. */
    private class ResponseProtocol(
        val kind: String?,
        val errorCount: Int?,
        val errorCode: String?,
        val errors: String?,
        val hasData: Boolean? = null,
    )

    private fun inspectResponse(
        response: NetstatResponse,
        graphQl: GraphQlParser.Request?,
    ): ResponseProtocol {
        if (graphQl == null) return ResponseProtocol(null, null, null, null)
        val outcome = inspectGraphQlErrors(response)
        val errors = outcome?.errors
        return ResponseProtocol(
            kind = TransactionKind.GRAPHQL,
            errorCount = errors?.size,
            errorCode = errors?.firstOrNull()?.code,
            errors = errors?.takeIf { it.isNotEmpty() }?.let { list ->
                GraphQlErrorSerializer.serialize(
                    list.map { GraphQlErrorCapture(it.message, it.code, it.path, it.location) }
                )
            },
            hasData = outcome?.hasData,
        )
    }

    public suspend fun completeHttpTransaction(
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
        bodyClosedAt: Long? = null,
    ) {
        val requestHeaders = serializeHeaders(request.headers)
        val responseHeaders = serializeHeaders(response.headers)
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }

        // Deleted while it ran (Clear all, the storage limit between two hops of a redirect): there is
        // no row to finish, and nothing would ever name this file.
        if (!dao.exists(transactionId)) {
            response.bodyRef?.let { bodyStorage.delete(it) }
            return
        }

        @Suppress("NAME_SHADOWING")
        val response = redacted(response)
        val protocol = inspectResponse(response, inspectGraphQlRequest(request))

        // Read off the body file before the transaction, so the write lock is not held across it.
        val search = searchContent(transactionId, request, response)

        // One transaction: a reader must never see the row finished without its response — the
        // feed would render a complete call with no code and no size until the next write.
        db.withTransaction {
            dao.updateStatus(transactionId, status)
            protocol.kind?.let { dao.setKindIfUnset(transactionId, it) }
            if (errorType != null) {
                dao.updateError(transactionId, errorType, errorMessage)
            }
            // The in-progress row was written before OkHttp added its own headers; these are the
            // ones that went on the wire.
            dao.updateRequestHeaders(transactionId, requestHeaders)

            // Upserted: every hop of a redirect completes the same row; the last one is the answer.
            dao.upsertHttpResponse(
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
                    bodyClosedAt = bodyClosedAt,
                    truncated = response.bodyTruncated,
                    fullSize = response.bodyFullSize,
                    gqlHasData = protocol.hasData,
                )
            )

            saveTiming(transactionId, timings, errorType)

            if (tags.isNotEmpty()) {
                dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
            }

            dao.insertSearchContent(search)
        }
        onStored()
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
        // A cut body is left out like a large one: whole or not at all.
        val requestBody = if (request.bodyTruncated) null else searchableBody(request.bodyRef, request.bodySize)
        val responseBody = if (response.bodyTruncated) null else searchableBody(response.bodyRef, response.bodySize)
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

    public suspend fun saveHttpTransaction(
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
        bodyClosedAt: Long? = null,
    ): Long {
        val status = when {
            errorType != null -> "failed"
            response.code >= 400 -> "error"
            else -> "complete"
        }
        @Suppress("NAME_SHADOWING")
        val request = redacted(request)
        @Suppress("NAME_SHADOWING")
        val response = redacted(response)
        val graphQl = inspectGraphQlRequest(request)
        val protocol = inspectResponse(response, graphQl)

        val responseHeaders = serializeHeaders(response.headers)

        // One transaction, as in completeHttpTransaction: the row is terminal on arrival, so it must
        // not be visible before its response is.
        return db.withTransaction {
            val transactionId = dao.insertEntry(
                EntryEntity(
                    type = EntryType.HTTP,
                    timestamp = System.currentTimeMillis(),
                    status = status,
                    sessionId = NetstatSession.id,
                    process = NetstatSession.processName,
                    errorType = errorType,
                    errorMessage = errorMessage,
                    kind = protocol.kind,
                )
            )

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
                    bodyClosedAt = bodyClosedAt,
                    truncated = response.bodyTruncated,
                    fullSize = response.bodyFullSize,
                    gqlHasData = protocol.hasData,
                )
            )

            saveTiming(transactionId, timings, errorType)

            if (tags.isNotEmpty()) {
                dao.insertTags(tags.map { TransactionTagEntity(transactionId, it) })
            }

            dao.insertSearchContent(searchContent(transactionId, request, response))
            transactionId
        }.also { onStored() }
    }

    internal fun getFilteredTransactionsPaged(filterState: FilterState): PagingSource<Int, FeedRow> {
        filterState.searchQuery?.takeIf { it.isNotBlank() }?.let { query ->
            val (sql, args) = buildSearchQuery(query, filterState)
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
     * Deletes the oldest finished rows, with their messages and bodies, once the capture takes more
     * than [maxBytes], until it is back under four fifths of it. Rows still running are not
     * candidates, so this can end over the limit: it then has nothing left to delete, and stops.
     *
     * Another process of the app may be doing the same. Both name the same oldest rows, so the worst
     * of it is one batch too many.
     *
     * @return how many rows were deleted.
     */
    internal suspend fun trimStorage(maxBytes: Long): Int {
        if (storedBytes() <= maxBytes) return 0
        val target = maxBytes / 5 * 4
        var deleted = 0
        while (storedBytes() > target) {
            val oldest = dao.oldestFinished(TRIM_BATCH)
            if (oldest.isEmpty()) break
            // One transaction a batch: each commit makes every open list, in every process, query again.
            val refs = oldest.flatMap { dao.getBodyRefs(it) }
            db.withTransaction { oldest.forEach { dao.deleteEntry(it) } }
            refs.forEach { bodyStorage.delete(it) }
            deleted += oldest.size
        }
        return deleted
    }

    /**
     * Body files plus the database's pages in use. Not the size of the database file: SQLite keeps
     * the pages a delete frees, so that size never falls and a trim measured by it would not stop.
     */
    internal fun storedBytes(): Long {
        val pages = pragma("page_count") - pragma("freelist_count")
        return pages * pragma("page_size") + bodyStorage.totalBytes()
    }

    private fun pragma(name: String): Long =
        db.query(SimpleSQLiteQuery("PRAGMA $name")).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /**
     * Drops body files nothing points at any more. See [BodyStorage.pruneOrphans] for what leaves
     * them behind; [startedAt] is the moment this process began capturing, so a body still being
     * written is never mistaken for one whose row never arrived.
     */
    internal suspend fun pruneOrphanBodies(startedAt: Long): Int =
        bodyStorage.pruneOrphans(dao.getAllBodyRefs().toSet(), startedAt - ORPHAN_GRACE_MS)

    /**
     * Closes out everything a run that is over left running: rows of another session whose process
     * is this one (a previous instance of it) or is not running at all. See [NetstatSession] for why
     * a different session alone is not enough in a multi-process app.
     *
     * Nothing writes a terminal state at shutdown, because there is no callback that reliably
     * arrives before a process is killed. Startup is the one moment when the abandoned rows can be
     * named exactly, so this is the only place they are closed.
     *
     * @param running names of this app's processes running now ([NetstatSession.runningProcesses]).
     * @return how many rows were reconciled.
     */
    internal suspend fun reconcileInterrupted(running: Set<String>): Int {
        val session = NetstatSession.id
        val process = NetstatSession.processName
        // An empty list would bind as "NOT IN ()"; a name no process has keeps the statement plain.
        val others = (running - process).ifEmpty { setOf("") }.toList()
        return dao.markInterruptedTransactions(session, process, others) +
            dao.markInterruptedConnections(session, process, others)
    }

    public suspend fun getTransactionCount(): Int = dao.getTransactionCount()

    public suspend fun getErrorCount(): Int = dao.getErrorCount()

    internal fun observeTransactionCount(): Flow<Int> = dao.observeTransactionCount()

    internal fun observeNewestEntryId(): Flow<Long> = dao.observeNewestEntryId()

    internal fun observeErrorCount(): Flow<Int> = dao.observeErrorCount()

    internal fun getAllTags(): Flow<List<String>> = dao.getAllTags()

    internal suspend fun addTag(transactionId: Long, tag: String) {
        dao.insertTag(TransactionTagEntity(transactionId, tag))
    }

    /** Marks a call that a mock rule changed. A tag, so that the list filters by it and exports say it. */
    public suspend fun markMocked(transactionId: Long) {
        dao.insertTags(listOf(TransactionTagEntity(transactionId, MOCK_TAG)))
    }

    internal suspend fun removeTag(transactionId: Long, tag: String) {
        dao.deleteTag(transactionId, tag)
    }

    /**
     * Moves a still-running connection to a non-terminal [status] ("open", "closing"). A row that
     * already reached "closed" or "failed" is left alone — the terminal state of a connection is
     * final, and a stale update must not put a failed socket back on screen as a live one.
     */
    public suspend fun updateTransactionStatusIfLive(transactionId: Long, status: String) {
        dao.updateStatusIfLive(transactionId, status)
    }

    internal fun getBodyFile(ref: String) = bodyStorage.read(ref)

    internal fun getBodyBytes(ref: String) = bodyStorage.readBytes(ref)

    // WebSocket methods

    /**
     * Creates the row for a connection still being established: status "connecting", the request
     * half only, no `http_responses` row at all — a connection that never got a response must not
     * be represented by a fake one. Designs 2s ("Connecting") and 2t ("Failed") render from exactly
     * this state. [ConnectionRecorder] calls it, as the first thing it writes.
     *
     * A WebSocket completes it with [completeWebSocketHandshake] once the handshake response
     * arrives.
     */
    internal suspend fun saveConnectionConnecting(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
        startedAt: Long = System.currentTimeMillis(),
    ): Long {
        @Suppress("NAME_SHADOWING")
        val url = redactor.url(url)
        val address = ConnectionAddress.parse(url)
        val transactionId = dao.insertEntry(
            EntryEntity(
                type = EntryType.CONNECTION,
                protocol = protocol,
                timestamp = startedAt,
                status = "connecting",
                sessionId = NetstatSession.id,
                process = NetstatSession.processName,
            )
        )
        dao.insertHttpRequest(
            HttpRequestEntity(
                transactionId = transactionId,
                // A WebSocket opens with a GET; other protocols have no method, and the row says
                // which protocol it is instead.
                method = if (protocol == ConnectionProtocol.WEBSOCKET) "GET" else protocol.uppercase(),
                url = url,
                host = address.host,
                path = address.path,
                scheme = address.scheme,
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
    public suspend fun completeWebSocketHandshake(
        transactionId: Long,
        responseCode: Int,
        responseHeaders: Map<String, List<String>>,
        durationMs: Long = 0L,
        tlsVersion: String? = null,
        cipherSuite: String? = null,
        httpProtocol: String? = null,
        certificateChain: String? = null,
        pinning: PinningCapture? = null,
        requestHeaders: Map<String, List<String>>? = null,
    ) {
        requestHeaders?.let { dao.updateRequestHeaders(transactionId, serializeHeaders(it)) }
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
     * A connection reported open through the public API: its response half — [statusCode] (0 when
     * the protocol has none) and [responseHeaders] — and the "open" status, unless it already ended.
     */
    internal suspend fun markConnectionOpened(
        transactionId: Long,
        statusCode: Int?,
        responseHeaders: Map<String, List<String>>,
        durationMs: Long,
    ) {
        // Always written, even for a bare opened(): the response row is how the connection screen
        // knows it got as far as open once a later failure has overwritten the status, and where the
        // time it took is kept. Code 0 is "none reported"; the screen shows no code chip for it.
        dao.upsertHttpResponse(
            HttpResponseEntity(
                transactionId = transactionId,
                statusCode = statusCode ?: 0,
                headers = serializeHeaders(responseHeaders),
                bodyRef = null,
                bodyPreview = null,
                contentType = null,
                size = 0L,
                durationMs = durationMs,
                tlsVersion = null,
                cipherSuite = null,
            )
        )
        dao.updateStatusIfLive(transactionId, "open")
    }

    /**
     * Terminal transition of a connection — final [status] ("closed" / "failed") plus the moment
     * it ended, written together so the lifecycle row never shows a status without its timestamp.
     */
    public suspend fun closeTransaction(
        transactionId: Long,
        status: String,
        closedAt: Long = System.currentTimeMillis(),
    ) {
        dao.updateClosed(transactionId, status, closedAt)
    }

    
    /** A connection's newest message and close frame, for its screens; see [TransactionDao.getConnectionSummary]. */
    internal fun getConnectionSummary(transactionId: Long): Flow<ConnectionMessageSummary> =
        dao.getConnectionSummary(transactionId).distinctUntilChanged()

    /** A connection's message rate over its last [windowMs]; see [TransactionDao.getMessageRate]. */
    internal fun getMessageRate(transactionId: Long, windowMs: Long): Flow<List<RateTick>> =
        dao.getMessageRate(transactionId, windowMs).distinctUntilChanged()

    /** One message, for its own screen (1n). Null once it has been cleared. */
    internal fun getMessage(messageId: Long): Flow<WebSocketFrameRecord?> =
        dao.getMessage(messageId).map { it?.toFrameRecord() }

    internal fun getWebSocketStats(transactionId: Long): Flow<List<WebSocketDirectionStats>> =
        dao.getWebSocketStats(transactionId)

    /**
     * Distinct labels of one connection's messages — 3k's "Message ▾" on a graphql-ws socket.
     */
    internal fun getMessageLabels(transactionId: Long): Flow<List<String>> =
        dao.getMessageLabels(transactionId)

    /**
     * The header's counts, measured through [filterState] so they describe the list on screen
     * rather than the whole capture (1b / 3c).
     */
    internal fun observeFeedStats(filterState: FilterState): Flow<FeedStats> {
        val (sql, args) = buildStatsQuery(filterState)
        return dao.observeFeedStats(SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    /** Bodies left out of the search index because they exceeded the configured limit. */
    internal fun observeOmittedBodies(): Flow<Int> = dao.observeOmittedBodies()

    /** Protocols this capture has seen — whether the "GraphQL" chip exists at all. */
    internal fun observeCapturedKinds(): Flow<List<String>> = dao.observeCapturedKinds()

    /** Connection protocols this capture has seen — a chip each beside "GraphQL". */
    internal fun observeCapturedProtocols(): Flow<List<String>> = dao.observeCapturedProtocols()

    /** Hosts this capture has seen, for the filters sheet to offer. */
    internal fun observeCapturedHosts(): Flow<List<String>> = dao.observeCapturedHosts()

    /**
     * Every header number in one pass over the transactions the filter selects.
     *
     * Deliberately does not join `transaction_tags`: the tag filters are `EXISTS` subqueries, so
     * there is no row fan-out and `COUNT(*)` counts transactions rather than tag pairs.
     */
    private fun buildStatsQuery(filter: FilterState): Pair<String, List<Any>> {
        // The messages count is a scalar subquery in the SELECT list, which SQLite reads before the
        // WHERE — so its arguments go first.
        val messageArgs = mutableListOf<Any>()
        val messageConditions = feedConditions(filter, messageArgs)
        val args = mutableListOf<Any>()
        val conditions = httpConditions(filter, args)
        val messages = buildString {
            // Lean on purpose: the feed's tag join, GROUP BY and per-row subqueries change nothing
            // about which rows there are, and this re-runs on every captured frame. The joins it
            // keeps are the ones the conditions are written against — the request is the
            // connection's, through COALESCE, exactly as in FEED_FROM.
            append("SELECT COUNT(*) FROM entries e")
            append(" LEFT JOIN entries p ON p.id = e.parentId")
            append(" LEFT JOIN http_requests req ON req.transactionId = COALESCE(e.parentId, e.id)")
            append(" LEFT JOIN http_responses resp ON resp.transactionId = e.id")
            append(" WHERE e.parentId IS NOT NULL")
            messageConditions.forEach { append(" AND ").append(it) }
        }
        val sql = StringBuilder(
            """
            SELECT ($messages) AS messages,
                   COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN resp.statusCode >= 400 OR e.status = 'failed' THEN 1 ELSE 0 END), 0) AS errors,
                   COALESCE(SUM(CASE WHEN e.kind IN ('graphql', 'graphql-ws') THEN 1 ELSE 0 END), 0) AS operations,
                   COALESCE(SUM(CASE WHEN resp.gqlErrorCount > 0 THEN 1 ELSE 0 END), 0) AS operationErrors
            FROM entries e
            LEFT JOIN entries p ON p.id = e.parentId
            LEFT JOIN http_requests req ON req.transactionId = e.id
            LEFT JOIN http_responses resp ON resp.transactionId = e.id
            """.trimIndent()
        )
        // Counts describe transactions; a frame is not a request or an operation.
        sql.append(" WHERE e.parentId IS NULL")
        if (conditions.isNotEmpty()) {
            sql.append(" AND ")
            sql.append(conditions.joinToString(" AND "))
        }
        return sql.toString() to (messageArgs + args)
    }

    /** Distinct GraphQL operation names, for 3c's "Operation ▾" menu. */
    internal fun getOperationNames(): Flow<List<String>> = dao.getOperationNames()

    // Batch queries for export

    internal suspend fun getTransactionDetails(ids: List<Long>): List<TransactionDetail> =
        // SQLite before 3.32 (every API level up to 30) binds at most 999 variables, and each id is
        // one in the IN lists below — an export of a long capture would otherwise throw.
        // Each chunk comes back in timestamp order; the exporters write rows as given, so restore
        // one order across chunks.
        ids.chunked(MAX_BOUND_IDS).flatMap { getTransactionDetailsChunk(it) }
            .sortedBy { it.transaction.timestamp }

    /**
     * The same, a few at a time: each is let go before the next ones are read, so an export of a
     * long capture never holds all of it.
     */
    internal suspend fun forEachTransactionDetail(ids: List<Long>, block: (TransactionDetail) -> Unit) {
        ids.chunked(MAX_BOUND_IDS).flatMap { dao.getTimes(it) }
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
            .chunked(EXPORT_CHUNK)
            .forEach { chunk -> getTransactionDetailsChunk(chunk.map { it.id }).forEach(block) }
    }

    private suspend fun getTransactionDetailsChunk(ids: List<Long>): List<TransactionDetail> {
        if (ids.isEmpty()) return emptyList()
        val transactions = dao.getEntriesById(ids)
        val requests = dao.getHttpRequestsByTransactionIds(ids).associateBy { it.transactionId }
        val responses = dao.getHttpResponsesByTransactionIds(ids).associateBy { it.transactionId }
        val tags = dao.getTagsByTransactionIds(ids).groupBy { it.transactionId }
        val messages = dao.getMessagesByParentIds(ids).groupBy { it.parentId }
        return transactions.map { tx ->
            TransactionDetail(
                transaction = tx,
                request = requests[tx.id],
                response = responses[tx.id],
                tags = tags[tx.id]?.map { it.tag } ?: emptyList(),
                messages = messages[tx.id] ?: emptyList(),
            )
        }
    }

    /**
     * The transactions behind what the list is showing — what "Export" from the list exports. Taken
     * off the very query the feed pages through, search included, so the file holds what was on
     * screen; a message in the results stands for its connection, the unit an export
     * is made of.
     */
    internal suspend fun getFilteredTransactionIds(filterState: FilterState): List<Long> {
        // Nothing narrows the list: every top-level row, without running the feed's joins over
        // every frame.
        if (!filterState.narrowsRows()) return dao.getAllTransactionIds()
        val (sql, args) = filterState.searchQuery?.takeIf { it.isNotBlank() }
            ?.let { buildSearchQuery(it, filterState) }
            ?: buildFilterQuery(filterState)
        return dao.rawIds(
            SimpleSQLiteQuery(
                "SELECT id FROM (SELECT COALESCE(parentId, id) AS id, MAX(timestamp) AS ts" +
                    " FROM ($sql) GROUP BY COALESCE(parentId, id)) ORDER BY ts DESC",
                args.toTypedArray(),
            )
        )
    }

    /**
     * Whether exporting [ids] means carrying more messages than [maxCount] or [maxBytes] — a
     * long-lived socket is one id with any number of frames behind it.
     */
    internal suspend fun hasManyMessages(ids: List<Long>, maxCount: Int, maxBytes: Long): Boolean =
        ids.chunked(MAX_BOUND_IDS).any { dao.countMessages(it) > maxCount || dao.messageBytes(it) > maxBytes }

    internal suspend fun getAllTransactionIds(): List<Long> {
        return dao.getAllTransactionIds()
    }

    /** Count of transactions matching the current filter/search — drives the "Show N results"
     *  CTA (1g) and the search result count (1h). */
    internal suspend fun countMatching(filterState: FilterState): Int {
        filterState.searchQuery?.takeIf { it.isNotBlank() }?.let { query ->
            val (sql, args) = buildSearchQuery(query, filterState)
            return dao.rawCount(SimpleSQLiteQuery("SELECT COUNT(*) FROM ($sql)", args.toTypedArray()))
        }
        // Counted off the same query the list pages through, so the number is rows-you-will-see.
        // Counting transactions instead would undercount every feed carrying messages.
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
                           req.path, req.host, req.method, req.gqlOperation, req.gqlOperationName,
                           e.type, e.kind
                    FROM transaction_search_content sc
                    LEFT JOIN entries e ON e.id = sc.transactionId
                    LEFT JOIN http_requests req ON req.transactionId = sc.transactionId
                    LEFT JOIN http_responses resp ON resp.transactionId = sc.transactionId
                    WHERE sc.transactionId = ?
                    """.trimIndent(),
                    arrayOf<Any>(transactionId),
                )
            )
            cursor.use {
                if (!it.moveToFirst()) return@withContext null
                // Compared against what the card actually draws — its path, host and method badge, or a
                // GraphQL operation in place of the path. The badge of a socket or an
                // operation says that instead of the method.
                // Not against the whole URL: a hit in the query string is in `url` and nowhere on
                // the card, and calling that self-evident is how it would go unexplained.
                val method: String? = it.getString(7)
                val drawn = if (it.getString(9) != null) {
                    listOf(it.getString(6), "${it.getString(8).orEmpty()} ${it.getString(9)}")
                } else {
                    val badge = method.takeIf { _ ->
                        it.getString(10) == EntryType.HTTP && it.getString(11)?.let(TransactionKind::isApplicationKind) != true
                    }
                    listOf(it.getString(5), it.getString(6), badge)
                }
                val onCard = drawn
                    .any { field -> field?.contains(query, ignoreCase = true) == true }
                if (onCard) return@withContext null
                excerptAround(it.getString(1), query)?.let { e -> return@withContext SearchMatch("response body", e) }
                excerptAround(it.getString(2), query)?.let { e -> return@withContext SearchMatch("request body", e) }
                headerMatch(it.getString(3), query)?.let { e -> return@withContext SearchMatch("response header", e) }
                headerMatch(it.getString(4), query)?.let { e -> return@withContext SearchMatch("request header", e) }
                // Left over: what `url` and the method carry and the card does not.
                excerptAround(it.getString(0), query)?.let { e -> return@withContext SearchMatch("URL", e) }
                method?.takeIf { m -> m.contains(query, ignoreCase = true) }?.let { m -> SearchMatch("method", m) }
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

    /**
     * Free-text search (1h): a substring scan of the URL, the method and the stored header / body
     * previews.
     *
     * Substring, not token prefix — what gets typed here is a fragment of an id, a header value or
     * a JSON key, and an index that only matched whole words would quietly miss most of them. The
     * cost of scanning is paid once per settled query rather than once per keystroke, because the
     * field is debounced before it reaches this.
     *
     * Messages are searched by their own payload, never by their connection's URL — that would return every message of a socket for a search that named its host. Only a
     * payload stored whole is searched ([SEARCHABLE_SUB_ENTRY]), the same whole-or-nothing rule as
     * bodies, and what is left out is counted for the no-results state.
     *
     * The rest of the filter is replaced by the search, as it always was, with two exceptions: a
     * mute (a muted row stays hidden — finding it again is what unmuting is for), and a connection
     * scope, inside which a search means "in this socket".
     */
    private fun buildSearchQuery(query: String, filter: FilterState): Pair<String, List<Any>> {
        val like = containing(query)
        val args = mutableListOf<Any>()
        // A label is not searched: it is a kind, and "next" would match every result frame of a
        // graphql-ws socket.
        // The name (an operation, a topic) is the protocol's own word for the message, whole and
        // short, so it is searched whatever the payload is — binary, or too big to search.
        val subEntryMatch = "(e.name $CONTAINS OR ($SEARCHABLE_SUB_ENTRY AND e.preview $CONTAINS))"
        val conditions = mutableListOf<String>()
        val scopeId = filter.scopeId
        if (scopeId != null) {
            conditions += "e.parentId = ? AND $subEntryMatch"
            args += scopeId
            repeat(2) { args += like }
        } else {
            conditions += "((e.parentId IS NULL AND (" +
                "req.url $CONTAINS OR req.host $CONTAINS OR req.path $CONTAINS OR req.method $CONTAINS" +
                " OR req.headers $CONTAINS OR resp.headers $CONTAINS" +
                " OR sc.requestBody $CONTAINS OR sc.responseBody $CONTAINS))" +
                " OR (e.parentId IS NOT NULL AND $subEntryMatch))"
            repeat(10) { args += like }
            conditions += mutedConditions(filter, args)
        }
        val sql = buildString {
            append("SELECT ").append(FEED_COLUMNS).append(' ').append(FEED_FROM)
            append(" LEFT JOIN transaction_search_content sc ON sc.transactionId = e.id")
            append(" WHERE ").append(conditions.joinToString(" AND "))
            append(" GROUP BY e.id ORDER BY e.timestamp DESC, e.id DESC")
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

    private fun serializeHeaders(headers: Map<String, List<String>>): String {
        return headersAdapter.toJson(headers)
    }

    /** `column IN (?, ?)`, its values appended to [args]. */
    private fun oneOf(column: String, values: Collection<String>, args: MutableList<Any>): String {
        args.addAll(values)
        return "$column IN (${values.joinToString(",") { "?" }})"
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
        // "GraphQL" (3c) covers both transports it runs over; any
        // other value is a connection's protocol (`websocket`, `mqtt`), matching the connection
        // and every message on it.
        // Several are alternatives.
        if (filter.kinds.isNotEmpty()) {
            val (application, connection) = filter.kinds.partition(TransactionKind::isApplicationKind)
            val kinds = if (TransactionKind.GRAPHQL in application) application + TransactionKind.GRAPHQL_WS else application
            conditions.add(
                listOfNotNull(
                    kinds.takeIf { it.isNotEmpty() }?.let { oneOf(KIND_EXPR, it, args) },
                    connection.takeIf { it.isNotEmpty() }?.let { oneOf(PROTOCOL_EXPR, it, args) },
                ).joinToString(" OR ", "(", ")"),
            )
        }
        if (filter.operationNames.isNotEmpty()) {
            conditions.add(oneOf("req.gqlOperationName", filter.operationNames, args))
        }
        if (filter.methods.isNotEmpty()) {
            conditions.add(oneOf("req.method", filter.methods, args))
        }
        filter.statusCodeRange?.let { range ->
            conditions.add("resp.statusCode >= ? AND resp.statusCode <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        statusBucketCondition(filter)?.let { conditions.add(it) }
        filter.host?.let {
            conditions.add("req.host $CONTAINS")
            args.add(containing(it))
        }
        filter.pathContains?.let {
            conditions.add("req.path $CONTAINS")
            args.add(containing(it))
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
            conditions.add("$SIZE_EXPR >= ?")
            args.add(it)
        }
        filter.maxSize?.let {
            conditions.add("$SIZE_EXPR <= ?")
            args.add(it)
        }
        if (filter.contentTypes.isNotEmpty()) {
            conditions.add(filter.contentTypes.joinToString(" OR ", "(", ")") { "resp.contentType $CONTAINS" })
            filter.contentTypes.forEach { args.add(containing(it)) }
        }
        filter.timeRange?.let { range ->
            conditions.add("e.timestamp >= ? AND e.timestamp <= ?")
            args.add(range.first)
            args.add(range.last)
        }
        // A frame carries its connection's tags, so both tests read the connection's row; on `e.id`
        // a `tag:` filter dropped the frames of a tagged socket and `-tag:` let them through.
        filter.includeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = COALESCE(e.parentId, e.id) AND tt2.tag IN ($placeholders))")
            args.addAll(tags)
        }
        filter.excludeTags.takeIf { it.isNotEmpty() }?.let { tags ->
            val placeholders = tags.joinToString(",") { "?" }
            conditions.add("NOT EXISTS (SELECT 1 FROM transaction_tags tt2 WHERE tt2.transactionId = COALESCE(e.parentId, e.id) AND tt2.tag IN ($placeholders))")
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
        val conditions = feedConditions(filter, args)
        val sql = buildString {
            append("SELECT ").append(FEED_COLUMNS).append(' ').append(FEED_FROM)
            if (conditions.isNotEmpty()) {
                append(" WHERE ").append(conditions.joinToString(" AND "))
            }
            append(" GROUP BY e.id ORDER BY e.timestamp DESC, e.id DESC")
        }
        return sql to args
    }

    /** How many rows of the feed, as narrowed by [filter], were stored after [id]. */
    internal fun observeCountAfter(id: Long, filter: FilterState): Flow<Int> {
        val args = mutableListOf<Any>()
        val conditions = feedConditions(filter, args) + "e.id > ?"
        args += id
        // The tag join repeats a row once per tag.
        val sql = "SELECT COUNT(DISTINCT e.id) $FEED_FROM WHERE " + conditions.joinToString(" AND ")
        return dao.observeCount(SimpleSQLiteQuery(sql, args.toTypedArray())).distinctUntilChanged()
    }

    /**
     * Everything the feed is narrowed by: [httpConditions], the connection scope and its frame
     * filters, and the mutes. Written against [FEED_FROM]'s joins — the request row is the
     * connection's for a sub-entry — so whoever counts the feed has to use those joins too.
     */
    private fun feedConditions(filter: FilterState, args: MutableList<Any>): List<String> {
        val conditions = httpConditions(filter, args).toMutableList()

        // Scoped to one connection (3i/3k): its entries replace the feed, and it does not.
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
        filter.labels.takeIf { it.isNotEmpty() }?.let { labels ->
            conditions.add("e.label IN (${labels.joinToString(",") { "?" }})")
            args.addAll(labels)
        }
        // A scope names the connection outright, and the list opened it on purpose — inside one,
        // a mute would only empty the screen (scopeToConnection starts a fresh filter anyway).
        if (scopeId == null) conditions += mutedConditions(filter, args)
        return conditions
    }

    /**
     * Hide a connection's messages, or one kind of message, and nothing else: a transaction has no
     * parent, so neither condition can touch it — the socket's own row stays. Both sides are
     * COALESCEd because a NULL inside `NOT (… IN …)` would hide the row instead of keeping it.
     */
    private fun mutedConditions(filter: FilterState, args: MutableList<Any>): List<String> {
        val conditions = mutableListOf<String>()
        filter.mutedConnections.takeIf { it.isNotEmpty() }?.let { keys ->
            // The same string connectionKey() builds on the Kotlin side.
            conditions.add(
                "NOT (e.parentId IS NOT NULL AND (COALESCE(req.host, '') || COALESCE(req.path, '')) " +
                    "IN (${keys.joinToString(",") { "?" }}))"
            )
            args.addAll(keys)
        }
        filter.mutedMessages.takeIf { it.isNotEmpty() }?.let { labels ->
            // The same choice messageLabel() makes.
            conditions.add(
                "NOT (e.parentId IS NOT NULL AND COALESCE(e.label, e.subtype, '') " +
                    "IN (${labels.joinToString(",") { "?" }}))"
            )
            args.addAll(labels)
        }
        filter.mutedNames.takeIf { it.isNotEmpty() }?.let { names ->
            conditions.add(
                "NOT (e.parentId IS NOT NULL AND COALESCE(e.name, '') IN (${names.joinToString(",") { "?" }}))"
            )
            args.addAll(names)
        }
        return conditions
    }

}

/** Transactions read at once while exporting. */
private const val EXPORT_CHUNK = 20

/** Rows deleted between two measurements of what the capture takes. */
private const val TRIM_BATCH = 50

/** A substring test whose argument is [containing]: what is typed is text, not a LIKE pattern. */
private const val CONTAINS = "LIKE ? ESCAPE '\\'"

private fun containing(text: String): String =
    "%" + text.take(MAX_PATTERN_CHARS).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

/**
 * SQLite throws on a LIKE pattern over 50,000 bytes, which a pasted body easily is. This many
 * characters stay under it whatever they are: three bytes each at most, two for an escaped one.
 */
private const val MAX_PATTERN_CHARS = 10_000

/** How large the exchange was, not how much of it was kept, wherever that is known. */
private const val SIZE_EXPR = "(COALESCE(req.fullSize, req.size) + COALESCE(resp.fullSize, resp.size, 0))"

/** Ids bound per query, well under SQLite's 999-variable limit on older platforms. */
private const val MAX_BOUND_IDS = 500

/**
 * How old an unreferenced body file has to be before the startup sweep takes it. "Older than this
 * process" alone is enough for this process's own captures, but not for another process of the same
 * app that was capturing before this one started: its files are older than this process and some
 * are still waiting for their rows — frames held in the buffer, a download whose row is written when
 * it ends. A file being written keeps a fresh mtime; one waiting longer than this is a real orphan,
 * or will be collected at a later launch.
 */
private const val ORPHAN_GRACE_MS = 10 * 60_000L

/** Not just "mock", which an app that mocks by its own means may well use as a tag. */
internal const val MOCK_TAG = "netstat-mock"
