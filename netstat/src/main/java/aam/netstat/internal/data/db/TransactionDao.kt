package aam.netstat.internal.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
internal interface TransactionDao {

    @Insert
    suspend fun insertEntry(entity: EntryEntity): Long

    @Insert
    suspend fun insertEntries(entities: List<EntryEntity>)

    @Insert
    suspend fun insertHttpRequest(entity: HttpRequestEntity)

    @Insert
    suspend fun insertHttpResponse(entity: HttpResponseEntity)

    /**
     * Inserts the response row of a transaction that may already have one — the WebSocket
     * handshake, which can be recorded on open and again on a later failure carrying a response.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHttpResponse(entity: HttpResponseEntity)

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

    /**
     * The whole feed, unfiltered (design 1b).
     *
     * One SELECT over one table. `COALESCE(e.parentId, e.id)` is what makes a frame or an event
     * carry its connection's host, path and tags — so the filters, the search excerpt and the row's
     * own subtitle all read from the same place a transaction reads from, and `kind` likewise falls
     * back to the connection's, because a frame of a graphql-ws socket is GraphQL traffic even
     * though the protocol was recognised on the socket. The response join keys on `e.id`, which no
     * sub-entry has a response row for, so `statusCode` is null exactly where it should be.
     */
    @Query(FEED_QUERY)
    fun getEntriesPaged(): PagingSource<Int, FeedRow>

    @RawQuery(observedEntities = [EntryEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class])
    fun getFilteredEntriesPaged(query: SupportSQLiteQuery): PagingSource<Int, FeedRow>

    @Transaction
    @Query("SELECT * FROM entries WHERE id = :id")
    fun getEntryById(id: Long): Flow<EntryEntity?>

    @Query("SELECT * FROM http_requests WHERE transactionId = :id")
    fun getHttpRequest(id: Long): Flow<HttpRequestEntity?>

    @Query("SELECT * FROM http_responses WHERE transactionId = :id")
    fun getHttpResponse(id: Long): Flow<HttpResponseEntity?>

    @Query("SELECT tag FROM transaction_tags WHERE transactionId = :id")
    fun getTags(id: Long): Flow<List<String>>

    @Query("DELETE FROM entries")
    suspend fun deleteAll()

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteEntry(id: Long)

    /**
     * Body files one transaction still points at — its own two halves plus every sub-entry that
     * outgrew the inline preview. Bodies live in files that no foreign key can reach, so a delete
     * has to name them before the rows naming them are gone.
     */
    @Query(
        """
        SELECT bodyRef FROM http_requests WHERE transactionId = :id AND bodyRef IS NOT NULL
        UNION SELECT bodyRef FROM http_responses WHERE transactionId = :id AND bodyRef IS NOT NULL
        UNION SELECT bodyRef FROM entries WHERE (id = :id OR parentId = :id) AND bodyRef IS NOT NULL
        """
    )
    suspend fun getBodyRefs(id: Long): List<String>

    /** The same, for everything [deleteOlderThan] is about to take — sub-entries included. */
    @Query(
        """
        SELECT bodyRef FROM http_requests WHERE bodyRef IS NOT NULL AND transactionId IN
            (SELECT id FROM entries WHERE parentId IS NULL AND timestamp < :timestamp)
        UNION SELECT bodyRef FROM http_responses WHERE bodyRef IS NOT NULL AND transactionId IN
            (SELECT id FROM entries WHERE parentId IS NULL AND timestamp < :timestamp)
        UNION SELECT bodyRef FROM entries WHERE bodyRef IS NOT NULL AND
            (id IN (SELECT id FROM entries WHERE parentId IS NULL AND timestamp < :timestamp)
             OR parentId IN (SELECT id FROM entries WHERE parentId IS NULL AND timestamp < :timestamp))
        """
    )
    suspend fun getBodyRefsOlderThan(timestamp: Long): List<String>

    /** Every body file the database still points at — the reachable set of a storage sweep. */
    @Query(
        """
        SELECT bodyRef FROM http_requests WHERE bodyRef IS NOT NULL
        UNION SELECT bodyRef FROM http_responses WHERE bodyRef IS NOT NULL
        UNION SELECT bodyRef FROM entries WHERE bodyRef IS NOT NULL
        """
    )
    suspend fun getAllBodyRefs(): List<String>

    /** Sub-entries go with their connection through the cascade, so this only names the parents. */
    @Query("DELETE FROM entries WHERE parentId IS NULL AND timestamp < :timestamp")
    suspend fun deleteOlderThan(timestamp: Long)

    @Query("SELECT COUNT(*) FROM entries WHERE parentId IS NULL")
    suspend fun getTransactionCount(): Int

    @Query(
        """
        SELECT COUNT(*) FROM entries e
        LEFT JOIN http_responses r ON r.transactionId = e.id
        WHERE e.parentId IS NULL AND (r.statusCode >= 400 OR e.status = 'failed')
        """
    )
    suspend fun getErrorCount(): Int

    @Query("SELECT COUNT(*) FROM entries WHERE parentId IS NULL")
    fun observeTransactionCount(): Flow<Int>

    /**
     * Everything the list header counts, through the active filter, in one pass.
     *
     * A [RawQuery] because the WHERE clause is the same one the list is paging through — the header
     * reporting the whole capture while the feed shows a slice of it is exactly the mismatch this
     * exists to prevent.
     */
    @RawQuery(observedEntities = [EntryEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class])
    fun observeFeedStats(query: SupportSQLiteQuery): Flow<FeedStats>

    /**
     * Which application protocols this capture has seen at all — the "GraphQL" / "SSE" chips only
     * exist once there is something to filter to. Deliberately unfiltered: a chip that vanished
     * because the *other* active filter excluded its traffic could never be used to get it back.
     */
    @Query("SELECT DISTINCT kind FROM entries WHERE kind IS NOT NULL")
    fun observeCapturedKinds(): Flow<List<String>>

    @Query(
        """
        SELECT COUNT(*) FROM entries e
        LEFT JOIN http_responses r ON r.transactionId = e.id
        WHERE e.parentId IS NULL AND (r.statusCode >= 400 OR e.status = 'failed')
        """
    )
    fun observeErrorCount(): Flow<Int>

    @Query("UPDATE entries SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    /**
     * Non-terminal status write ("open", "closing"): a row that already reached "closed" or
     * "failed" keeps its terminal status, so a late-committing update from an earlier lifecycle
     * callback can never resurrect a connection that is already over.
     */
    @Query("UPDATE entries SET status = :status WHERE id = :id AND status NOT IN ('closed', 'failed')")
    suspend fun updateStatusIfLive(id: Long, status: String)

    /**
     * HTTP transactions a dead run left in flight. No end time is written: there never was one, and
     * a guess here would show up as a duration the response never took.
     */
    @Query(
        """
        UPDATE entries SET status = 'interrupted'
         WHERE parentId IS NULL AND status = 'in_progress'
           AND (sessionId IS NULL OR sessionId != :sessionId)
        """
    )
    suspend fun markInterruptedTransactions(sessionId: Long): Int

    /**
     * Connections a dead run left open. Unlike a transaction these do get an end time, because one
     * can be told rather than invented: the last frame that arrived, or failing that the moment the
     * connection opened. Never "now" — the row would claim a socket that was live for days.
     */
    @Query(
        """
        UPDATE entries
           SET status = 'interrupted',
               closedAt = COALESCE(
                   closedAt,
                   (SELECT MAX(sub.timestamp) FROM entries sub WHERE sub.parentId = entries.id),
                   timestamp)
         WHERE parentId IS NULL AND status IN ('connecting', 'open', 'closing')
           AND (sessionId IS NULL OR sessionId != :sessionId)
        """
    )
    suspend fun markInterruptedConnections(sessionId: Long): Int

    /**
     * Streams a dead run left running. Their status says "complete" because the response headers
     * did arrive; what never arrived is the rest of the body, so the row is marked interrupted and
     * given the same last-event-we-saw end time. One that already failed keeps its failure.
     */
    @Query(
        """
        UPDATE entries
           SET status = 'interrupted',
               closedAt = COALESCE(
                   (SELECT MAX(sub.timestamp) FROM entries sub WHERE sub.parentId = entries.id),
                   timestamp)
         WHERE parentId IS NULL AND kind = :sseKind AND closedAt IS NULL AND status != 'failed'
           AND (sessionId IS NULL OR sessionId != :sessionId)
        """
    )
    suspend fun markInterruptedStreams(sessionId: Long, sseKind: String): Int

    @Query("UPDATE entries SET errorType = :errorType, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateError(id: Long, errorType: String?, errorMessage: String?)

    @Query("UPDATE entries SET closedAt = :closedAt WHERE id = :id")
    suspend fun updateClosedAt(id: Long, closedAt: Long?)

    /** Terminal transition of a connection: its final status and when it ended, in one write. */
    @Query("UPDATE entries SET status = :status, closedAt = :closedAt WHERE id = :id")
    suspend fun updateClosed(id: Long, status: String, closedAt: Long?)

    @Query("UPDATE entries SET eventCount = :eventCount WHERE id = :id")
    suspend fun updateEventCount(id: Long, eventCount: Int)

    @Query("UPDATE entries SET kind = :kind WHERE id = :id AND kind IS NULL")
    suspend fun setKindIfUnset(id: Long, kind: String)

    /**
     * Bodies that were too large to index, across the capture. The search screen reports it rather
     * than letting "no matches" stand for "no matches in what we looked at".
     */
    @Query("SELECT COALESCE(SUM(omittedBodies), 0) FROM transaction_search_content")
    fun observeOmittedBodies(): Flow<Int>

    @Query("SELECT DISTINCT tag FROM transaction_tags ORDER BY tag")
    fun getAllTags(): Flow<List<String>>

    /** Named GraphQL operations captured so far — the options of design 3c's "Operation ▾" menu. */
    @Query("SELECT DISTINCT gqlOperationName FROM http_requests WHERE gqlOperationName IS NOT NULL ORDER BY gqlOperationName")
    fun getOperationNames(): Flow<List<String>>

    @Query("DELETE FROM transaction_tags WHERE transactionId = :transactionId AND tag = :tag")
    suspend fun deleteTag(transactionId: Long, tag: String)

    // --- one connection's entries ---

    @Query("SELECT * FROM entries WHERE parentId = :transactionId AND type = 'ws_frame' ORDER BY timestamp ASC")
    fun getFrames(transactionId: Long): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries WHERE id = :frameId")
    fun getEntry(frameId: Long): Flow<EntryEntity?>

    @Query(
        """
        SELECT status AS direction, COUNT(*) AS count, COALESCE(SUM(size), 0) AS totalSize
        FROM entries WHERE parentId = :transactionId AND type = 'ws_frame'
        GROUP BY status
        """
    )
    fun getWebSocketStats(transactionId: Long): Flow<List<WebSocketDirectionStats>>

    /** Distinct `event:` names of one stream, for the 3L "Event ▾" filter menu. */
    @Query(
        """
        SELECT DISTINCT eventName FROM entries
        WHERE parentId = :transactionId AND type = 'sse_event' AND eventName IS NOT NULL
        ORDER BY eventName
        """
    )
    fun getStreamEventNames(transactionId: Long): Flow<List<String>>

    /** Distinct graphql-ws message types on one socket, for the 3k "Message ▾" filter menu. */
    @Query(
        """
        SELECT DISTINCT gqlType FROM entries
        WHERE parentId = :transactionId AND type = 'ws_frame' AND gqlType IS NOT NULL
        ORDER BY gqlType
        """
    )
    fun getSocketMessageTypes(transactionId: Long): Flow<List<String>>

    /** Grows the recorded response size as a stream keeps arriving (design 3j's "4.2 KB"). */
    @Query("UPDATE http_responses SET size = :size WHERE transactionId = :id")
    suspend fun updateResponseSize(id: Long, size: Long)

    // --- batch queries for export ---

    @Query("SELECT * FROM entries WHERE id IN (:ids) ORDER BY timestamp ASC")
    suspend fun getEntriesById(ids: List<Long>): List<EntryEntity>

    @Query("SELECT * FROM http_requests WHERE transactionId IN (:ids)")
    suspend fun getHttpRequestsByTransactionIds(ids: List<Long>): List<HttpRequestEntity>

    @Query("SELECT * FROM http_responses WHERE transactionId IN (:ids)")
    suspend fun getHttpResponsesByTransactionIds(ids: List<Long>): List<HttpResponseEntity>

    @Query("SELECT * FROM transaction_tags WHERE transactionId IN (:ids)")
    suspend fun getTagsByTransactionIds(ids: List<Long>): List<TransactionTagEntity>

    @RawQuery
    suspend fun getFilteredTransactionIds(query: SupportSQLiteQuery): List<EntryEntity>

    @RawQuery
    suspend fun rawCount(query: SupportSQLiteQuery): Int

    @Query("SELECT id FROM entries WHERE parentId IS NULL ORDER BY timestamp DESC")
    suspend fun getAllTransactionIds(): List<Long>
}

/**
 * A sub-entry's effective protocol: its own, or the connection's. A graphql-ws frame is GraphQL
 * traffic even though only the socket was ever recognised as speaking it, so the filter and the
 * projection have to agree on that — this is the one expression both read.
 */
internal const val KIND_EXPR = "COALESCE(e.kind, p.kind)"

/**
 * The closing frame's "14 frames · 2m 41s" chip (1b), measured over its connection's entries.
 *
 * Projected here rather than asked per row: it used to be a suspending lookup fired from the
 * feed's `produceState`, one round trip per close frame on screen, kept honest by a cache in the
 * ViewModel that had to be invalidated whenever anything was captured. A page holds thirty rows
 * and at most a handful of them close a connection, so the correlated subquery runs a handful of
 * times against `parentId`'s index — and the row arrives already knowing what it has to say.
 */
private const val CLOSING_FRAME = "e.parentId IS NOT NULL AND e.subtype = 'close'"

private const val CONNECTION_FRAMES_EXPR = """
    CASE WHEN $CLOSING_FRAME
        THEN (SELECT COUNT(*) FROM entries f WHERE f.parentId = e.parentId) END
"""

private const val CONNECTION_LIFETIME_EXPR = """
    CASE WHEN $CLOSING_FRAME
        THEN (SELECT COALESCE(MAX(f.timestamp) - MIN(f.timestamp), 0)
              FROM entries f WHERE f.parentId = e.parentId) END
"""

/**
 * The feed's projection, written once.
 *
 * Kept as a constant so the paged query and the search query cannot disagree about it — the pair of
 * hand-maintained column lists they used to be is exactly how one of them ended up a column short.
 */
internal const val FEED_COLUMNS = """
    e.id, e.parentId, e.type, e.timestamp, e.status, e.errorType, e.errorMessage,
    e.closedAt, $KIND_EXPR AS kind, e.eventCount,
    e.subtype, e.preview, e.size, e.closeCode, e.closeReason,
    e.gqlType, e.gqlOperationName, e.eventName, e.eventId,
    req.method, req.url, req.host, req.path, req.size AS requestSize,
    req.gqlOperation AS opType, req.gqlOperationName AS opName, req.gqlPersisted,
    resp.statusCode, resp.size AS responseSize, resp.durationMs, resp.contentType,
    resp.gqlErrorCount, resp.gqlErrorCode,
    $CONNECTION_FRAMES_EXPR AS connectionFrames,
    $CONNECTION_LIFETIME_EXPR AS connectionLifetimeMs,
    GROUP_CONCAT(tt.tag) AS tags
"""

internal const val FEED_FROM = """
    FROM entries e
    LEFT JOIN entries p ON p.id = e.parentId
    LEFT JOIN http_requests req ON req.transactionId = COALESCE(e.parentId, e.id)
    LEFT JOIN http_responses resp ON resp.transactionId = e.id
    LEFT JOIN transaction_tags tt ON tt.transactionId = COALESCE(e.parentId, e.id)
"""

private const val FEED_QUERY = "SELECT $FEED_COLUMNS $FEED_FROM GROUP BY e.id ORDER BY e.timestamp DESC"
