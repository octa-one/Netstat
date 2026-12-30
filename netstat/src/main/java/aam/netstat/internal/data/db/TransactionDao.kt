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

    /** Ignores tags already on the row: a transaction completed twice (a redirect) keeps one each. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(entities: List<TransactionTagEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchContent(entity: TransactionSearchContent)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTiming(entity: TransactionTimingEntity)

    @Query("SELECT * FROM transaction_timings WHERE transactionId = :id")
    fun getTiming(id: Long): Flow<TransactionTimingEntity?>

    /**
     * The whole feed, unfiltered (design 1b).
     *
     * One SELECT over one table. `COALESCE(e.parentId, e.id)` is what makes a message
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
            (SELECT id FROM entries WHERE $EXPIRED)
        UNION SELECT bodyRef FROM http_responses WHERE bodyRef IS NOT NULL AND transactionId IN
            (SELECT id FROM entries WHERE $EXPIRED)
        UNION SELECT bodyRef FROM entries WHERE bodyRef IS NOT NULL AND
            (id IN (SELECT id FROM entries WHERE $EXPIRED)
             OR parentId IN (SELECT id FROM entries WHERE $EXPIRED))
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
    @Query("DELETE FROM entries WHERE $EXPIRED")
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

    /** Rises with every new row, messages included. One index lookup, however large the capture. */
    @Query("SELECT COALESCE(MAX(id), 0) FROM entries")
    fun observeNewestEntryId(): Flow<Long>

    /** Rows of the filtered feed newer than an id: what arrived above a list scrolled away from its top. */
    @RawQuery(observedEntities = [EntryEntity::class, HttpRequestEntity::class, HttpResponseEntity::class, TransactionTagEntity::class])
    fun observeCount(query: SupportSQLiteQuery): Flow<Int>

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
     * Which application protocols this capture has seen at all — the "GraphQL" chip only
     * exists once there is something to filter to. Deliberately unfiltered: a chip that vanished
     * because the *other* active filter excluded its traffic could never be used to get it back.
     */
    @Query("SELECT DISTINCT kind FROM entries WHERE kind IS NOT NULL")
    fun observeCapturedKinds(): Flow<List<String>>

    /** Connection protocols captured — a chip each (`WebSocket`, `MQTT`), unfiltered for the same reason. */
    @Query("SELECT DISTINCT protocol FROM entries WHERE type = '${EntryType.CONNECTION}' AND protocol IS NOT NULL ORDER BY protocol")
    fun observeCapturedProtocols(): Flow<List<String>>

    /** Every host captured, of requests and connections alike — the filters sheet's list, unfiltered too. */
    @Query("SELECT DISTINCT host FROM http_requests WHERE host != '' ORDER BY host")
    fun observeCapturedHosts(): Flow<List<String>>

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
           AND (process IS NULL OR process = :process OR process NOT IN (:running))
        """
    )
    suspend fun markInterruptedTransactions(sessionId: Long, process: String, running: List<String>): Int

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
           AND (process IS NULL OR process = :process OR process NOT IN (:running))
        """
    )
    suspend fun markInterruptedConnections(sessionId: Long, process: String, running: List<String>): Int

    @Query("UPDATE entries SET errorType = :errorType, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateError(id: Long, errorType: String?, errorMessage: String?)

    @Query("UPDATE entries SET mocked = 1 WHERE id = :id")
    suspend fun markMocked(id: Long)

    /** How a connection said it ended, for protocols whose close is not a frame of its own. */
    @Query("UPDATE entries SET closeCode = :code, closeReason = :reason WHERE id = :id")
    suspend fun updateCloseDetails(id: Long, code: Int?, reason: String?)

    /** Terminal transition of a connection: its final status and when it ended, in one write. */
    @Query("UPDATE entries SET status = :status, closedAt = :closedAt WHERE id = :id")
    suspend fun updateClosed(id: Long, status: String, closedAt: Long?)

    @Query("UPDATE entries SET droppedMessages = :count WHERE id = :id")
    suspend fun updateDroppedMessages(id: Long, count: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM entries WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("UPDATE entries SET kind = :kind WHERE id = :id AND kind IS NULL")
    suspend fun setKindIfUnset(id: Long, kind: String)

    /**
     * Bodies too large to index, plus text messages too large to search ([OMITTED_SUB_ENTRY]),
     * across the capture. The search screen reports it rather than letting "no matches" stand for
     * "no matches in what we looked at".
     */
    @Query(
        "SELECT COALESCE((SELECT SUM(omittedBodies) FROM transaction_search_content), 0)" +
            " + (SELECT COUNT(*) FROM entries WHERE $OMITTED_SUB_ENTRY)"
    )
    fun observeOmittedBodies(): Flow<Int>

    @Query("SELECT DISTINCT tag FROM transaction_tags ORDER BY tag")
    fun getAllTags(): Flow<List<String>>

    /** Named GraphQL operations captured so far — the options of design 3c's "Operation ▾" menu. */
    @Query("SELECT DISTINCT gqlOperationName FROM http_requests WHERE gqlOperationName IS NOT NULL ORDER BY gqlOperationName")
    fun getOperationNames(): Flow<List<String>>

    @Query("DELETE FROM transaction_tags WHERE transactionId = :transactionId AND tag = :tag")
    suspend fun deleteTag(transactionId: Long, tag: String)

    // --- one connection's entries ---

    /**
     * A connection's newest message and newest close frame — everything the connection screens
     * used to find by loading every message. Always one row; its fields are null for a connection
     * with no messages and for any other row. "Newest" breaks ties by id, which
     * follows the recorder's queue order.
     *
     * The newest message is one step back on the `(parentId, timestamp)` index. The close frame is
     * not indexed: the lookup walks the socket's rows newest first until one carries a code, which on
     * a live socket (none yet) is every row — still no payload read and no row built, the same order
     * of cost as [getWebSocketStats]' scan.
     */
    @Query(
        """
        SELECT m.lastAt AS lastAt, cf.closeCode AS closeCode, cf.closeReason AS closeReason, cf.timestamp AS closeAt
        FROM (
            SELECT (
                SELECT timestamp FROM entries
                WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}'
                ORDER BY timestamp DESC, id DESC LIMIT 1
            ) AS lastAt
        ) m
        LEFT JOIN entries cf ON cf.id = (
            SELECT id FROM entries
            WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}' AND closeCode IS NOT NULL
            ORDER BY timestamp DESC, id DESC LIMIT 1
        )
        """
    )
    fun getConnectionSummary(transactionId: Long): Flow<ConnectionMessageSummary>

    /**
     * A connection's messages counted per [RATE_TICK_MS] slice, from [windowMs] before the earlier of
     * its newest message and its `closedAt`. The chart's window ends at "now" (at or after the newest
     * message) or at the close, so this always covers it, even for a row that recorded a message
     * after its close — and it is bounded by the window, not by the socket's age or its message
     * count. The `(parentId, timestamp)` index makes both bounds a range read.
     */
    @Query(
        """
        SELECT timestamp / $RATE_TICK_MS AS tick, COUNT(*) AS count FROM entries
        WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}'
          AND timestamp >= (
              SELECT MIN(newest.ts, COALESCE(conn.closedAt, newest.ts))
              FROM (
                  SELECT timestamp AS ts FROM entries
                  WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}'
                  ORDER BY timestamp DESC LIMIT 1
              ) newest, entries conn
              WHERE conn.id = :transactionId
          ) - :windowMs
        GROUP BY tick ORDER BY tick
        """
    )
    fun getMessageRate(transactionId: Long, windowMs: Long): Flow<List<RateTick>>

    /** One message. Null for anything else. */
    @Query(
        """
        SELECT * FROM entries
        WHERE id = :messageId AND type = '${EntryType.MESSAGE}'
        """
    )
    fun getMessage(messageId: Long): Flow<EntryEntity?>

    @Query(
        """
        SELECT status AS direction, COUNT(*) AS count, COALESCE(SUM(size), 0) AS totalSize
        FROM entries WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}'
        GROUP BY status
        """
    )
    fun getWebSocketStats(transactionId: Long): Flow<List<WebSocketDirectionStats>>

    /**
     * Distinct labels of one connection's messages — the options of 3k's "Message ▾".
     */
    @Query(
        """
        SELECT DISTINCT label FROM entries
        WHERE parentId = :transactionId AND type = '${EntryType.MESSAGE}' AND label IS NOT NULL
        ORDER BY label
        """
    )
    fun getMessageLabels(transactionId: Long): Flow<List<String>>

    @Query("UPDATE http_requests SET headers = :headers WHERE transactionId = :id")
    suspend fun updateRequestHeaders(id: Long, headers: String)

    /** The oldest rows the storage limit may delete: top-level, and over. */
    @Query(
        """
        SELECT id FROM entries
         WHERE parentId IS NULL
           AND status NOT IN ('in_progress', 'connecting', 'open', 'closing')
         ORDER BY timestamp ASC, id ASC LIMIT :limit
        """
    )
    suspend fun oldestFinished(limit: Int): List<Long>

    // --- batch queries for export ---

    @Query("SELECT * FROM entries WHERE id IN (:ids) ORDER BY timestamp ASC, id ASC")
    suspend fun getEntriesById(ids: List<Long>): List<EntryEntity>

    @Query("SELECT id, timestamp FROM entries WHERE id IN (:ids)")
    suspend fun getTimes(ids: List<Long>): List<EntryTime>

    @Query("SELECT * FROM http_requests WHERE transactionId IN (:ids)")
    suspend fun getHttpRequestsByTransactionIds(ids: List<Long>): List<HttpRequestEntity>

    @Query("SELECT * FROM http_responses WHERE transactionId IN (:ids)")
    suspend fun getHttpResponsesByTransactionIds(ids: List<Long>): List<HttpResponseEntity>

    @Query("SELECT * FROM transaction_tags WHERE transactionId IN (:ids)")
    suspend fun getTagsByTransactionIds(ids: List<Long>): List<TransactionTagEntity>

    /** Every message of [ids], oldest first: what an export writes under each row. */
    @Query(
        "SELECT * FROM entries WHERE parentId IN (:ids) AND type = '${EntryType.MESSAGE}' ORDER BY timestamp ASC, id ASC"
    )
    suspend fun getMessagesByParentIds(ids: List<Long>): List<EntryEntity>

    /** How many messages hang off [ids] — the export sheet's estimate checks it before a dry run. */
    @Query("SELECT COUNT(*) FROM entries WHERE parentId IN (:ids) AND type = '${EntryType.MESSAGE}'")
    suspend fun countMessages(ids: List<Long>): Int

    /** The wire bytes of those messages, for the same check. */
    @Query("SELECT COALESCE(SUM(size), 0) FROM entries WHERE parentId IN (:ids) AND type = '${EntryType.MESSAGE}'")
    suspend fun messageBytes(ids: List<Long>): Long

    @RawQuery
    suspend fun rawIds(query: SupportSQLiteQuery): List<Long>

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

/** A row's connection protocol, own or its connection's — a message is filtered with the socket it came over. */
internal const val PROTOCOL_EXPR = "COALESCE(e.protocol, p.protocol)"

/**
 * A socket's frame count, projected onto the one row that prints it — the socket's own
 * ("7 frames · 2.1 s"). A page holds thirty rows and few of them are sockets, so the correlated
 * subquery runs a handful of times against `parentId`'s index, and the row arrives knowing it.
 * It used to be a suspending lookup per row, kept honest by a cache that every capture cleared.
 */
private const val CONNECTION_FRAMES_EXPR = """
    CASE WHEN e.type = '${EntryType.CONNECTION}'
        THEN (SELECT COUNT(*) FROM entries f WHERE f.parentId = e.id)
    END
"""

/**
 * A message whose stored preview is its whole text — the only ones the list's search reads, the
 * way a body is indexed whole or not at all. Decided when the message was captured, where the
 * protocol is known: a binary frame's preview is a `[binary, 12 B]` placeholder that would match
 * "binary" everywhere, and a text message cut off at the preview would match on half of itself.
 */
internal const val SEARCHABLE_SUB_ENTRY = "(e.isText = 1 AND e.previewComplete = 1)"

/**
 * Top-level rows past the retention cutoff (`:timestamp`) that are no longer live. A live row is
 * skipped however old it is: in a multi-process app another process may still be writing to it —
 * a socket open for longer than the retention period — and deleting it
 * would cascade its frames away underneath that writer. Once it ends it goes at the next launch.
 */
private const val EXPIRED =
    "parentId IS NULL AND timestamp < :timestamp" +
        " AND status NOT IN ('in_progress', 'connecting', 'open', 'closing')"

/** The text messages [SEARCHABLE_SUB_ENTRY] leaves out because of their size — never binary ones. */
private const val OMITTED_SUB_ENTRY =
    "type = '${EntryType.MESSAGE}' AND isText = 1 AND previewComplete = 0"

/**
 * The feed's projection, written once.
 *
 * Kept as a constant so the paged query and the search query cannot disagree about it — the pair of
 * hand-maintained column lists they used to be is exactly how one of them ended up a column short.
 */
internal const val FEED_COLUMNS = """
    e.id, e.parentId, e.type, e.timestamp, e.status, e.errorType, e.errorMessage, e.mocked,
    e.closedAt, $KIND_EXPR AS kind, $PROTOCOL_EXPR AS protocol,
    e.subtype, e.preview, e.size, e.closeCode, e.closeReason,
    e.label, e.name,
    req.method, req.url, req.host, req.path, req.size AS requestSize,
    req.gqlOperation AS opType, req.gqlOperationName AS opName, req.gqlPersisted,
    resp.statusCode, resp.size AS responseSize, resp.durationMs, resp.contentType,
    COALESCE(resp.truncated, 0) AS responseTruncated, resp.fullSize AS responseFullSize,
    resp.gqlErrorCount, resp.gqlErrorCode,
    CASE WHEN resp.statusCode >= 400 THEN substr(resp.bodyPreview, 1, 2048) END AS errorBody,
    $CONNECTION_FRAMES_EXPR AS connectionFrames,
    GROUP_CONCAT(tt.tag) AS tags
"""

internal const val FEED_FROM = """
    FROM entries e
    LEFT JOIN entries p ON p.id = e.parentId
    LEFT JOIN http_requests req ON req.transactionId = COALESCE(e.parentId, e.id)
    LEFT JOIN http_responses resp ON resp.transactionId = e.id
    LEFT JOIN transaction_tags tt ON tt.transactionId = COALESCE(e.parentId, e.id)
"""

private const val FEED_QUERY = "SELECT $FEED_COLUMNS $FEED_FROM GROUP BY e.id ORDER BY e.timestamp DESC, e.id DESC"

/** An entry's place in time, without the entry. */
internal class EntryTime(val id: Long, val timestamp: Long)
