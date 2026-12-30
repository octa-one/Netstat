package aam.netstat.internal.data

import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.api.RetentionPeriod
import aam.netstat.internal.NetstatSession
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.data.db.RATE_TICK_MS
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.ui.list.FilterState
import aam.netstat.internal.ui.list.connectionKey
import aam.netstat.internal.ui.list.messageLabel
import aam.netstat.internal.util.NetstatJson
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pins what the feed, search, mutes, label filters and the startup repair do with each kind of
 * row, through the repository's own queries — written before the storage was made generic, so that
 * change has to keep every one of these answers.
 *
 * Most of this SQL is assembled at runtime ([androidx.room.RawQuery]) or compares string values,
 * neither of which Room checks at compile time: a renamed row type there compiles and quietly
 * returns nothing. These tests are what notices.
 */
@RunWith(AndroidJUnit4::class)
class StorageCharacterizationTest {

    private lateinit var db: NetstatDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var scope: CoroutineScope
    private lateinit var bodies: BodyStorage

    private var plainId = 0L
    private var graphQlId = 0L
    private var socketId = 0L
    private var streamId = 0L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NetstatDatabase::class.java).build()
        bodies = BodyStorage(context)
        repo = TransactionRepository(db, bodies, NetstatConfig(), NetstatJson.moshi)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        seed()
    }

    @After
    fun tearDown() {
        scope.cancel()
        // Not closed: a paging source starts a job on Room's own threads, and one that first runs after
        // the close throws there and takes the process down. Each test has its own in-memory database.
    }

    // --- fixture ---------------------------------------------------------------------------

    // The public fromBody() writes through the initialised library; these write to [bodies].
    private fun req(method: String, url: String, body: String? = null) = body?.toByteArray().let { bytes ->
        NetstatRequest(
            method, url, emptyMap(), bodyRef = bytes?.let { bodies.write(it) }, bodySize = bytes?.size?.toLong() ?: 0,
            bodyPreview = BodyStorage.extractPreview(bytes), contentType = bytes?.let { "application/json" },
        )
    }

    private fun resp(body: String?, contentType: String? = "application/json", bodyRef: String? = null) =
        body?.toByteArray().let { bytes ->
            NetstatResponse(
                200, emptyMap(), bodyRef = bodyRef ?: bytes?.let { bodies.write(it) }, bodySize = bytes?.size?.toLong() ?: 0,
                bodyPreview = BodyStorage.extractPreview(bytes), contentType = contentType, durationMs = 5,
            )
        }

    private suspend fun seed() {
        plainId = repo.saveHttpTransaction(
            req("GET", "https://api.example.com/items"),
            resp("""{"id":"abc123"}"""),
            tags = listOf("api"),
        )
        graphQlId = repo.saveHttpTransaction(
            req("POST", "https://gql.example.com/graphql", """{"query":"query Countries { countries { code } }","operationName":"Countries"}"""),
            resp("""{"data":{"countries":[]}}"""),
            tags = emptyList(),
        )

        val socket = repo.openConnection(
            "wss://echo.example.com/socket", ConnectionProtocol.WEBSOCKET, emptyMap(), listOf("ws"), scope,
        )
        socket.write { id ->
            repo.completeWebSocketHandshake(id, 101, emptyMap())
            repo.updateTransactionStatusIfLive(id, "open")
        }
        socket.sent("hello world")
        // The recorder writes in call order, so the subscribe names the next that follows it.
        socket.sent(
            """{"type":"subscribe","id":"1","payload":{"operationName":"OrderUpdates","query":"subscription OrderUpdates { o }"}}""",
        )
        socket.received("""{"type":"next","id":"1","payload":{"data":{"o":1}}}""")
        socket.received("""{"type":"ka"}""")
        // Binary, so never searched by its payload — but by its name, which is the protocol's word.
        socket.received(ByteArray(12) { it.toByte() }, name = "sensors/temp")
        // Outgrows the preview, so it gets a file and is never searched by its payload.
        socket.received("oversized needle head " + "x".repeat(100_000))
        socket.closeFrame("received", 1000, "bye")
        socketId = socket.awaitWritten()!!
        val stored = repo.dao.getMessagesByParentIds(listOf(socketId))
        assertEquals(7, stored.size)
        // Too small for a file, so its bytes are in the row rather than lost behind the placeholder.
        assertEquals((0 until 12).map { it.toByte() }, stored.single { it.subtype == "binary" }.payload?.toList())

        // An event stream is an ordinary response: one row, with everything the app read as its body.
        streamId = repo.saveHttpTransaction(
            req("GET", "https://stream.example.com/v2/events"),
            resp("event: heartbeat\ndata: ping\n\ndata: unnamed zebra\n\n", contentType = "text/event-stream"),
            tags = emptyList(),
        )
    }

    private suspend fun feed(state: FilterState = FilterState()): List<FeedRow> {
        val result = repo.getFilteredTransactionsPaged(state)
            .load(PagingSource.LoadParams.Refresh(key = null, loadSize = 500, placeholdersEnabled = false))
        return (result as PagingSource.LoadResult.Page).data
    }

    /** Previews of the messages among [this] — what a search over messages found. */
    private fun List<FeedRow>.previews() = filter { it.parentId != null }.map { it.preview }.toSet()
    private fun List<FeedRow>.children(parent: Long) = filter { it.parentId == parent }

    // --- the feed --------------------------------------------------------------------------

    /** A GraphQL row draws its operation, not its path and method, so a hit there has to be explained. */
    @Test
    fun aMatchTheGraphQlRowDoesNotShowIsExplained() = runBlocking {
        assertNull(repo.searchMatch(graphQlId, "api.example"))
        assertEquals("URL", repo.searchMatch(graphQlId, "/graphql")?.field)
        assertEquals("method", repo.searchMatch(graphQlId, "POST")?.field)
        assertNull(repo.searchMatch(plainId, "/items"))
        assertNull(repo.searchMatch(plainId, "GET"))
    }

    @Test
    fun feedHoldsEveryRowWithItsShape() = runBlocking {
        val rows = feed()
        assertEquals(4, rows.count { it.parentId == null })
        assertEquals(7, rows.children(socketId).size)
        assertTrue(rows.children(streamId).isEmpty())

        val socket = rows.single { it.id == socketId }
        assertTrue(socket.isConnection)
        assertFalse(socket.isFrame)
        assertEquals(7, socket.connectionFrames)
        assertEquals(TransactionKind.GRAPHQL_WS, socket.kind)

        val stream = rows.single { it.id == streamId }
        assertFalse(stream.isConnection || stream.isFrame)
        assertNull(stream.kind)
        assertNull(stream.connectionFrames)

        rows.children(socketId).forEach { frame ->
            assertTrue(frame.isFrame)
            assertFalse(frame.isConnection)
            // A frame carries its connection's request columns and protocol.
            assertEquals("echo.example.com", frame.host)
            assertEquals("/socket", frame.path)
            assertEquals(TransactionKind.GRAPHQL_WS, frame.kind)
            assertEquals("ws", frame.tags)
            assertNull(frame.statusCode)
        }
        assertTrue(rows.single { it.preview == null && it.parentId == socketId }.isCloseFrame)

        val plain = rows.single { it.id == plainId }
        assertFalse(plain.isConnection || plain.isFrame)
        assertNull(plain.kind)
        assertEquals(TransactionKind.GRAPHQL, rows.single { it.id == graphQlId }.kind)
    }

    @Test
    fun aMockedCallIsMarkedInTheFeedWithoutATag() = runBlocking {
        repo.markMocked(plainId)
        assertEquals(listOf(plainId), feed().filter { it.mocked }.map { it.id })
        assertEquals("api", feed().single { it.id == plainId }.tags)
    }

    @Test
    fun framesAreLabelledByTheirProtocol() = runBlocking {
        val frames = feed().children(socketId).associateBy { it.preview }
        val subscribe = frames.values.single { it.preview?.contains("subscribe") == true }
        assertEquals("subscribe", subscribe.label)
        assertEquals("OrderUpdates", subscribe.name)
        val next = frames.values.single { it.preview?.contains("\"next\"") == true }
        assertEquals("next", next.label)
        assertEquals("OrderUpdates", next.name)
        assertNull(frames.getValue("hello world").label)

        assertEquals("next", messageLabel(next.label, next.subtype))
        assertEquals("text", frames.getValue("hello world").let { messageLabel(it.label, it.subtype) })
    }

    @Test
    fun aConnectionsSummaryAndRateReadOnlyItsNewestMessages() = runBlocking {
        val dao = repo.dao
        val t0 = 1_700_000_000_000L
        val conn = dao.insertEntry(
            EntryEntity(type = EntryType.CONNECTION, timestamp = t0, status = "closed", protocol = ConnectionProtocol.WEBSOCKET, closedAt = t0 + 120_000),
        )
        fun message(at: Long, closeCode: Int? = null, reason: String? = null) = EntryEntity(
            type = EntryType.MESSAGE, parentId = conn, timestamp = at, status = "received",
            subtype = if (closeCode != null) "close" else "text", closeCode = closeCode, closeReason = reason,
        )
        val empty = repo.getConnectionSummary(conn).first()
        assertEquals(listOf(null, null, null, null), listOf(empty.lastAt, empty.closeCode, empty.closeReason, empty.closeAt))
        assertTrue(repo.getMessageRate(conn, 60_000).first().isEmpty())

        // An early close frame, then the last two in one millisecond: a close frame and, after it in
        // id order, an ordinary message.
        listOf(message(t0 + 10, 4000, "early"), message(t0 + 60_000), message(t0 + 120_000, 1000, "bye"), message(t0 + 120_000))
            .forEach { dao.insertEntry(it) }

        val summary = repo.getConnectionSummary(conn).first()
        assertEquals(t0 + 120_000, summary.lastAt)
        assertEquals(1000, summary.closeCode)
        assertEquals("bye", summary.closeReason)
        assertEquals(t0 + 120_000, summary.closeAt)
        // A minute back from the newest: the message at t0 + 10 is out, the two sharing a tick are one row.
        val rate = repo.getMessageRate(conn, 60_000).first()
        assertEquals(listOf((t0 + 60_000) / RATE_TICK_MS to 1, (t0 + 120_000) / RATE_TICK_MS to 2), rate.map { it.tick to it.count })

        // A message recorded after the row's close: the chart ends at the close, and so does the window's anchor.
        dao.insertEntry(message(t0 + 600_000))
        assertEquals(3, repo.getMessageRate(conn, 60_000).first().filter { it.tick <= (t0 + 120_000) / RATE_TICK_MS }.sumOf { it.count })
    }

    @Test
    fun connectionQueriesReadTheirOwnMessages() = runBlocking {
        assertEquals(1000, repo.getConnectionSummary(socketId).first().closeCode)
        assertEquals(7, repo.getMessageRate(socketId, Long.MAX_VALUE / 2).first().sumOf { it.count })
        val stats = repo.getWebSocketStats(socketId).first().associate { it.direction to it.count }
        assertEquals(mapOf("sent" to 2, "received" to 5), stats)
        assertEquals(listOf("ka", "next", "subscribe"), repo.getMessageLabels(socketId).first())

        val frameId = feed().children(socketId).first().id
        assertEquals(socketId, repo.getMessage(frameId).first()?.transactionId)
        assertNull(repo.getMessage(plainId).first())

        assertEquals(
            setOf(TransactionKind.GRAPHQL, TransactionKind.GRAPHQL_WS),
            repo.observeCapturedKinds().first().toSet(),
        )
    }

    // --- search ----------------------------------------------------------------------------

    private suspend fun search(query: String, state: FilterState = FilterState()) =
        feed(state.copy(searchQuery = query))

    @Test
    fun searchReadsWholeTextMessagesOnly() = runBlocking {
        assertEquals(setOf("hello world"), search("hello").previews())
        // A binary frame's preview is a placeholder, not its payload.
        assertTrue(search("binary").none { it.parentId != null })
        // Oversized text is left out — and counted as left out.
        assertTrue(search("needle").isEmpty())
        assertEquals(
            repo.dao.getMessagesByParentIds(listOf(socketId)).joinToString { "${it.subtype} ref=${it.bodyRef} size=${it.size}" },
            1, repo.observeOmittedBodies().first(),
        )

        // An event stream is found by its body, as any response is.
        assertEquals(listOf(streamId), search("zebra").map { it.id })
        // The operation name a frame was resolved to is searchable.
        assertEquals(2, search("OrderUpdates").count { it.parentId == socketId })
        // A name is searched whatever the payload is: this frame is binary.
        assertEquals(listOf("binary"), search("sensors/").map { it.subtype })
        // A frame matches on its payload, never on its connection's URL.
        assertTrue(search("echo.example").none { it.parentId != null })
        assertEquals(listOf(socketId), search("echo.example").map { it.id })
    }

    @Test
    fun searchInsideAScopeStaysInIt() = runBlocking {
        val inSocket = search("o", FilterState(scopeId = socketId))
        assertTrue(inSocket.isNotEmpty())
        assertTrue(inSocket.all { it.parentId == socketId })
    }

    // --- mutes and label filters -------------------------------------------------------------

    @Test
    fun mutesHideMessagesNeverConnections() = runBlocking {
        val byConnection = feed(FilterState(mutedConnections = setOf(connectionKey("echo.example.com", "/socket"))))
        assertTrue(byConnection.children(socketId).isEmpty())
        assertTrue(byConnection.any { it.id == socketId })

        val byLabel = feed(FilterState(mutedMessages = setOf("ka")))
        assertEquals(6, byLabel.children(socketId).size)
        assertTrue(byLabel.children(socketId).none { it.label == "ka" })

        // Mutes apply to search too.
        assertTrue(search("hello", FilterState(mutedConnections = setOf(connectionKey("echo.example.com", "/socket")))).isEmpty())

        // A name hides one subject, whatever kind its messages are: the subscribe and its next.
        val byName = feed(FilterState(mutedNames = setOf("OrderUpdates")))
        assertEquals(5, byName.children(socketId).size)
        assertTrue(byName.children(socketId).none { it.name == "OrderUpdates" })
        assertTrue(search("OrderUpdates", FilterState(mutedNames = setOf("OrderUpdates"))).isEmpty())
    }

    @Test
    fun rowsStoredAfterAnotherAreCountedAsTheFilterShowsThem() = runBlocking {
        suspend fun after(id: Long, state: FilterState = FilterState()) = repo.observeCountAfter(id, state).first()
        val newest = feed().maxOf { it.id }
        assertEquals(0, after(newest))
        // Two tags: the join gives the row twice, and it is one row.
        repo.saveHttpTransaction(req("GET", "https://api.example.com/late"), resp("{}"), tags = listOf("a", "b"))
        assertEquals(1, after(newest))
        assertEquals(0, after(newest, FilterState(methods = setOf("POST"))))
        assertEquals(1, after(newest, FilterState(includeTags = setOf("b"))))
        assertEquals(7, after(socketId, FilterState(scopeId = socketId)))
    }

    @Test
    fun labelFiltersNarrowAScope() = runBlocking {
        val next = feed(FilterState(scopeId = socketId, labels = setOf("next")))
        assertEquals(1, next.size)
        assertEquals("next", next.single().label)

        val sent = feed(FilterState(scopeId = socketId, frameDirection = "sent"))
        assertEquals(2, sent.size)
        val binary = feed(FilterState(scopeId = socketId, frameTypes = setOf("binary")))
        assertEquals(1, binary.size)

        assertEquals(7, feed(FilterState(scopeId = socketId)).size)
        assertEquals(7, repo.countMatching(FilterState(scopeId = socketId)))
    }

    @Test
    fun graphQlFilterAdmitsGraphQlSocketsAndTheirFrames() = runBlocking {
        val rows = feed(FilterState(kinds = setOf(TransactionKind.GRAPHQL)))
        assertTrue(rows.any { it.id == graphQlId })
        assertTrue(rows.any { it.id == socketId })
        assertEquals(7, rows.children(socketId).size)
        assertTrue(rows.none { it.id == plainId || it.id == streamId })
    }

    @Test
    fun aProtocolFilterNarrowsToThatProtocolsConnectionsAndTheirMessages() = runBlocking {
        val mqtt = repo.openConnection("mqtt://broker.example.com/feed", "mqtt", emptyMap(), emptyList(), scope)
        mqtt.received("tick", label = "PUBLISH", name = "prices/eur")
        mqtt.received("tock", label = "PUBLISH", name = "prices/usd")
        mqtt.closed()
        val mqttId = mqtt.awaitWritten()!!

        val onlyMqtt = feed(FilterState(kinds = setOf("mqtt")))
        assertEquals(setOf(mqttId), onlyMqtt.map { it.parentId ?: it.id }.toSet())
        assertEquals(2, onlyMqtt.children(mqttId).size)

        val sockets = feed(FilterState(kinds = setOf(ConnectionProtocol.WEBSOCKET)))
        assertEquals(setOf(socketId), sockets.map { it.parentId ?: it.id }.toSet())
        assertEquals(7, sockets.children(socketId).size)

        assertEquals(listOf("mqtt", "websocket"), repo.observeCapturedProtocols().first())
        // A connection's host counts too, and each host once.
        val hosts = repo.observeCapturedHosts().first()
        assertTrue(hosts.containsAll(listOf("api.example.com", "echo.example.com", "gql.example.com", "stream.example.com")))
        assertEquals(hosts.distinct().sorted(), hosts)

        // Several protocols are alternatives, an application kind and a connection's alike.
        val both = feed(FilterState(kinds = setOf("mqtt", TransactionKind.GRAPHQL)))
        assertEquals(setOf(mqttId, graphQlId, socketId), both.map { it.parentId ?: it.id }.toSet())
    }

    @Test
    fun theValuesOfOneFilterAreAlternativesAndFiltersNarrowEachOther() = runBlocking {
        fun FilterState.ids() = runBlocking { feed(this@ids).filter { it.parentId == null }.map { it.id }.toSet() }
        val get = FilterState(methods = setOf("GET")).ids()
        val post = FilterState(methods = setOf("POST")).ids()
        assertTrue(plainId in get && graphQlId in post)
        assertEquals(get + post, FilterState(methods = setOf("GET", "POST")).ids())

        val json = FilterState(contentTypes = setOf("json")).ids()
        val stream = FilterState(contentTypes = setOf("event-stream")).ids()
        assertTrue(json.isNotEmpty() && streamId in stream)
        assertEquals(json + stream, FilterState(contentTypes = setOf("json", "event-stream")).ids())

        assertEquals(setOf(graphQlId), FilterState(operationNames = setOf("Countries", "Other")).ids())
        // Bind arguments are read in order: every set at once must still find the one row.
        val all = FilterState(
            kinds = setOf(TransactionKind.GRAPHQL, "mqtt"),
            operationNames = setOf("Countries", "Other"),
            methods = setOf("GET", "POST"),
            contentTypes = setOf("json", "xml"),
        )
        assertEquals(setOf(graphQlId), all.ids())
        assertEquals(1, repo.countMatching(all))
    }

    // --- startup repair and retention --------------------------------------------------------

    @Test
    fun exportDetailsCarryEachRowsOwnMessagesInOrder() = runBlocking {
        val details = repo.getTransactionDetails(listOf(plainId, socketId, streamId)).associateBy { it.transaction.id }
        assertEquals(emptyList<EntryEntity>(), details.getValue(plainId).messages)
        assertEquals(emptyList<EntryEntity>(), details.getValue(streamId).messages)
        val frames = details.getValue(socketId).messages
        assertEquals(7, frames.size)
        assertTrue(frames.all { it.parentId == socketId })
        assertEquals(frames.sortedBy { it.timestamp }, frames)
        // The export sheet's estimate budget: counted over messages only, per scope.
        assertTrue(repo.hasManyMessages(listOf(socketId), maxCount = 6, maxBytes = Long.MAX_VALUE))
        assertFalse(repo.hasManyMessages(listOf(socketId), maxCount = 7, maxBytes = Long.MAX_VALUE))
        assertFalse(repo.hasManyMessages(listOf(plainId), maxCount = 0, maxBytes = 0))
        assertTrue(repo.hasManyMessages(listOf(socketId), maxCount = Int.MAX_VALUE, maxBytes = 10))
    }

    @Test
    fun reconcileInASingleProcessAppClosesEveryOtherProcessRow() = runBlocking {
        // The usual case: nothing runs but this process, so the "not running" list is empty and is
        // bound as a placeholder no process name can match.
        val dao = repo.dao
        val old = System.currentTimeMillis() - 10_000
        val gone = dao.insertEntry(
            EntryEntity(type = EntryType.HTTP, timestamp = old, status = "in_progress", sessionId = NetstatSession.id + 1, process = "elsewhere")
        )
        assertEquals(1, repo.reconcileInterrupted(running = setOf(NetstatSession.processName)))
        assertEquals("interrupted", feed().single { it.id == gone }.status)
    }

    @Test
    fun reconcileClosesWhatAnotherSessionLeftRunning() = runBlocking {
        val other = NetstatSession.id + 1
        val old = System.currentTimeMillis() - 10_000
        val dao = repo.dao
        val http = dao.insertEntry(EntryEntity(type = EntryType.HTTP, timestamp = old, status = "in_progress", sessionId = other))
        val socket = dao.insertEntry(EntryEntity(type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET, timestamp = old, status = "open", sessionId = other))
        dao.insertEntry(EntryEntity(parentId = socket, type = EntryType.MESSAGE, timestamp = old + 500, status = "received", subtype = "text"))
        // This session's live socket is somebody's capture in progress.
        val mine = repo.saveConnectionConnecting("wss://live.example.com/", ConnectionProtocol.WEBSOCKET, emptyMap(), emptyList())
        // Multi-process: another process of the app that is running is mid-capture, one that is not
        // running is dead, and this process under another session id was a previous instance of it.
        val sibling = "${NetstatSession.processName}:sync"
        val inFlight = dao.insertEntry(
            EntryEntity(type = EntryType.HTTP, timestamp = old, status = "in_progress", sessionId = other, process = sibling)
        )
        val deadSibling = dao.insertEntry(
            EntryEntity(
                type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET, timestamp = old, status = "open",
                sessionId = other, process = "${NetstatSession.processName}:gone",
            )
        )
        val previousInstance = dao.insertEntry(
            EntryEntity(
                type = EntryType.HTTP, timestamp = old, status = "in_progress", sessionId = other,
                process = NetstatSession.processName,
            )
        )

        assertEquals(4, repo.reconcileInterrupted(running = setOf(NetstatSession.processName, sibling)))

        val byId = feed().associateBy { it.id }
        assertEquals("interrupted", byId.getValue(http).status)
        assertNull(byId.getValue(http).closedAt)
        assertEquals("interrupted", byId.getValue(socket).status)
        assertEquals(old + 500, byId.getValue(socket).closedAt)
        assertEquals("connecting", byId.getValue(mine).status)
        assertEquals("in_progress", byId.getValue(inFlight).status)
        assertEquals("interrupted", byId.getValue(deadSibling).status)
        assertEquals("interrupted", byId.getValue(previousInstance).status)
        assertEquals("open", byId.getValue(socketId).status)
    }

    @Test
    fun theRunningProcessesIncludeThisOne() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertTrue(NetstatSession.processName in NetstatSession.runningProcesses(context))
    }

    @Test
    fun retentionSkipsLiveRowsAndTakesSubEntriesAlong() = runBlocking {
        val dao = repo.dao
        val ancient = System.currentTimeMillis() - 2 * 3_600_000L
        val endedSocket = dao.insertEntry(EntryEntity(type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET, timestamp = ancient, status = "closed", closedAt = ancient + 1))
        dao.insertEntry(
            EntryEntity(parentId = endedSocket, type = EntryType.MESSAGE, timestamp = ancient, status = "sent", subtype = "text", bodyRef = "frame-ref")
        )
        val liveSocket = dao.insertEntry(EntryEntity(type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET, timestamp = ancient, status = "open"))
        val liveHttp = dao.insertEntry(EntryEntity(type = EntryType.HTTP, timestamp = ancient, status = "in_progress"))
        val endedHttp = dao.insertEntry(EntryEntity(type = EntryType.HTTP, timestamp = ancient, status = "complete"))

        assertEquals(listOf("frame-ref"), dao.getBodyRefsOlderThan(System.currentTimeMillis() - 3_600_000L))
        repo.deleteOlderThan(RetentionPeriod.ONE_HOUR)

        val ids = feed().map { it.id }.toSet()
        assertFalse(endedSocket in ids)
        assertFalse(endedHttp in ids)
        assertTrue(liveSocket in ids)
        assertTrue(liveHttp in ids)
        assertTrue(feed().none { it.parentId == endedSocket })
        // The fixture is recent and stays.
        assertTrue(listOf(plainId, graphQlId, socketId, streamId).all { it in ids })
    }

    @Test
    fun theStorageLimitTakesFinishedRowsOldestFirstAndStopsAtLiveOnes() = runBlocking {
        val dao = repo.dao
        val live = listOf(
            EntryEntity(type = EntryType.CONNECTION, protocol = ConnectionProtocol.WEBSOCKET, timestamp = 1, status = "open"),
            EntryEntity(type = EntryType.HTTP, timestamp = 1, status = "in_progress"),
        ).map { dao.insertEntry(it) }
        assertEquals(listOf(plainId, graphQlId), dao.oldestFinished(2))

        assertEquals(0, repo.trimStorage(repo.storedBytes()))
        assertEquals(4, feed().count { it.parentId == null && it.id !in live })

        val body = dao.getBodyRefs(plainId).single()
        // Cannot be met: it has to delete all it may and then stop, not loop. The fixture's socket
        // never closed, so it stays too, with its messages.
        assertEquals(3, repo.trimStorage(1))
        assertEquals(live.toSet() + socketId, feed().filter { it.parentId == null }.map { it.id }.toSet())
        assertEquals(7, feed().children(socketId).size)
        assertFalse(repo.getBodyFile(body)?.exists() == true)
    }

    @Test
    fun onlyAnErrorBringsItsBodyToTheFeed() = runBlocking {
        val body = """{"message":"No such user"}"""
        fun response(code: Int) = NetstatResponse(
            code, emptyMap(), bodyRef = null, bodySize = 10, bodyPreview = body, contentType = "application/json",
            durationMs = 5,
        )
        val missing = repo.saveHttpTransaction(req("GET", "https://api.example.com/users/1"), response(404), emptyList())
        val found = repo.saveHttpTransaction(req("GET", "https://api.example.com/users/2"), response(200), emptyList())
        val rows = feed()
        assertEquals(body, rows.single { it.id == missing }.errorBody)
        assertNull(rows.single { it.id == found }.errorBody)
    }

    @Test
    fun aRowDeletedWhileItRanIsNotCompletedAndLeavesNoFile() = runBlocking {
        val request = req("GET", "https://api.example.com/evicted")
        val id = repo.saveInProgressTransaction(request)
        repo.deleteTransaction(id)
        val response = resp("""{"late":true}""")
        repo.completeHttpTransaction(id, request, response, tags = emptyList())
        assertTrue(feed().none { it.id == id })
        assertFalse(repo.getBodyFile(response.bodyRef!!)?.exists() == true)
    }

    @Test
    fun whatIsTypedIsTextNotAPattern() = runBlocking {
        val odd = repo.saveHttpTransaction(req("GET", "https://api.example.com/a_b"), resp("""{"off":"100%"}"""), emptyList())
        val near = repo.saveHttpTransaction(req("GET", "https://api.example.com/axb"), resp("""{"off":"1000"}"""), emptyList())
        val found = { rows: List<FeedRow> -> rows.map { it.id }.filter { it == odd || it == near } }
        assertEquals(listOf(odd), found(search("a_b")))
        assertEquals(listOf(odd), found(search("100%")))
        assertEquals(emptyList<Long>(), found(search("a\\b")))
        assertEquals(listOf(odd), found(feed(FilterState(pathContains = "a_b"))))
        assertEquals(emptyList<Long>(), found(feed(FilterState(host = "api_example"))))
    }

    @Test
    fun aPastedBodyIsAQuerySQLiteAccepts() = runBlocking {
        // Three bytes a character, and characters that are escaped: the two ways a pattern outgrows its text.
        listOf("€", "%").forEach { assertTrue(search(it.repeat(100_000)).isEmpty()) }
    }

    @Test
    fun aUrlJavaRefusesIsStoredWithItsHostAndPath() = runBlocking {
        val id = repo.saveInProgressTransaction(req("GET", "https://api.example.com/find?q=a|b&f={x}"))
        val row = feed().single { it.id == id }
        assertEquals("api.example.com" to "/find", row.host to row.path)
        repo.saveHttpTransaction(req("GET", "not a url"), resp("{}"), emptyList())
        Unit
    }

    @Test
    fun redactionReachesTheUrlTheFileThePreviewAndTheMessages() = runBlocking {
        val redacting = TransactionRepository(
            db, bodies,
            NetstatConfig().apply {
                redactQueryParams = setOf("token")
                redactBodyFields = setOf("password")
            },
            NetstatJson.moshi,
        )
        val id = redacting.saveHttpTransaction(
            req("POST", "https://api.example.com/login?token=s3cret", """{"password":"s3cret"}"""),
            resp("""{"password":"s3cret","ok":true}"""),
            emptyList(),
        )
        val detail = redacting.getTransactionDetails(listOf(id)).single()
        assertEquals("https://api.example.com/login?token=**", detail.request!!.url)
        assertEquals("""{"password":"**"}""", redacting.getBodyBytes(detail.request.bodyRef!!)!!.decodeToString())
        assertEquals("""{"password":"**","ok":true}""", detail.response!!.bodyPreview)
        assertEquals(detail.response.size, redacting.getBodyBytes(detail.response.bodyRef!!)!!.size.toLong())

        val socket = redacting.openConnection("wss://e.example.com/s?token=s3cret", "websocket", emptyMap(), emptyList(), scope)
        socket.sent("""{"password":"s3cret"}""")
        val socketRow = socket.awaitWritten()!!
        assertEquals("""{"password":"**"}""", repo.dao.getMessagesByParentIds(listOf(socketRow)).single().preview)

        val stream = redacting.saveHttpTransaction(
            req("GET", "https://stream.example.com/login"),
            // The last line was cut off.
            resp("data: {\"password\":\"s3cret\"}\n\ndata: {\"password\":\"s3cr", contentType = "text/event-stream"), emptyList(),
        )
        val streamBody = redacting.getTransactionDetails(listOf(stream)).single().response!!.bodyRef!!
        assertEquals(
            "data: {\"password\":\"**\"}\n\ndata: {\"password\":\"**\"",
            redacting.getBodyBytes(streamBody)!!.decodeToString(),
        )

        val leaks = search("s3cret").map { it.id }
        assertEquals(emptyList<Long>(), leaks)
    }

    @Test
    fun deletingAConnectionNamesItsMessageFiles() = runBlocking {
        // The oversized frame was given a real file by the recorder.
        val frameFile = repo.dao.getMessagesByParentIds(listOf(socketId)).mapNotNull { it.bodyRef }.single()
        assertEquals(listOf(frameFile), repo.dao.getBodyRefs(socketId).filter { it == frameFile })
        assertTrue(repo.getBodyFile(frameFile)?.exists() == true)
        repo.deleteTransaction(socketId)
        assertTrue(feed().none { it.id == socketId || it.parentId == socketId })
        assertFalse(repo.getBodyFile(frameFile)?.exists() == true)
    }
}
