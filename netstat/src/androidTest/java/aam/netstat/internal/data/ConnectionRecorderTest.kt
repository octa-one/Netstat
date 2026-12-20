package aam.netstat.internal.data

import aam.netstat.api.ConnectionLabeler
import aam.netstat.api.LabeledConnection
import aam.netstat.api.LabeledMessage
import aam.netstat.api.MessageLabel
import aam.netstat.api.MessageLabeler
import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.util.NetstatJson
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The recorder's own rules: order, the budget, the end, and a row that disappears under it. */
@RunWith(AndroidJUnit4::class)
class ConnectionRecorderTest {

    private lateinit var db: NetstatDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var scope: CoroutineScope
    private lateinit var bodies: BodyStorage

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NetstatDatabase::class.java).build()
        bodies = BodyStorage(context)
        repo = TransactionRepository(db, bodies, NetstatConfig(), NetstatJson.moshi)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun recorder(
        insertRow: suspend () -> Long = { repo.saveConnectionConnecting("mqtt://broker.example.com", "mqtt", emptyMap(), emptyList()) },
        maxQueuedMessages: Int = ConnectionRecorder.DEFAULT_MAX_QUEUED_MESSAGES,
        maxQueuedBytes: Long = ConnectionRecorder.DEFAULT_MAX_QUEUED_BYTES,
        batchWindowMs: Long = ConnectionRecorder.DEFAULT_BATCH_WINDOW_MS,
        clock: () -> Long = System::currentTimeMillis,
        protocol: String = "mqtt",
        connection: LabeledConnection = LabeledConnection("mqtt://broker.example.com", protocol, emptyMap()),
        labelers: List<MessageLabeler> = emptyList(),
    ) = ConnectionRecorder(
        dao = repo.dao, bodyStorage = bodies, scope = scope, protocol = protocol, insertRow = insertRow,
        maxPayloadBytes = CAP, maxQueuedBytes = maxQueuedBytes, maxQueuedMessages = maxQueuedMessages,
        batchWindowMs = batchWindowMs, clock = clock, connection = connection, labelers = labelers,
    )

    private suspend fun messages(id: Long) = repo.dao.getMessagesByParentIds(listOf(id))

    @Test
    fun pastTheBudgetMessagesAreDroppedAndCountedButTheCloseIsNot() = runBlocking {
        // Holds the writer at the row insert, so everything below queues up behind it.
        val gate = CompletableDeferred<Unit>()
        val recorder = recorder(
            insertRow = {
                gate.await()
                repo.saveConnectionConnecting("mqtt://broker.example.com", "mqtt", emptyMap(), emptyList())
            },
            maxQueuedMessages = 5,
        )
        repeat(20) { recorder.received("m$it") }
        recorder.closed()
        gate.complete(Unit)
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        assertEquals((0 until 5).map { "m$it" }, messages(id).map { it.preview })
        val row = repo.dao.getEntriesById(listOf(id)).single()
        assertEquals(15, row.droppedMessages)
        assertEquals("closed", row.status)
    }

    @Test
    fun aGraphQlWsResultPastThePreviewKeepsItsLabelAndName() = runBlocking {
        val recorder = recorder(
            protocol = ConnectionProtocol.WEBSOCKET,
            insertRow = { repo.saveConnectionConnecting("wss://api.example.com/graphql", ConnectionProtocol.WEBSOCKET, emptyMap(), emptyList()) },
        )
        recorder.sent("""{"id":"1","type":"subscribe","payload":{"query":"subscription OnPrice { price }"}}""")
        // Far past the preview and the capture cap: stored cut, and no longer valid JSON.
        val rows = (1..20_000).joinToString(",")
        recorder.received("""{"id":"1","type":"next","payload":{"data":{"rows":[$rows]}}}""")
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        val stored = messages(id)
        assertEquals(listOf("subscribe", "next"), stored.map { it.label })
        assertEquals(listOf("OnPrice", "OnPrice"), stored.map { it.name })
        assertEquals("graphql-ws", repo.dao.getEntriesById(listOf(id)).single().kind)
    }

    @Test
    fun aHostLabelerNamesWhatTheCallerLeftUnlabelled() = runBlocking {
        var seen: LabeledConnection? = null
        val labeler = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection): ConnectionLabeler {
                seen = connection
                var count = 0
                return ConnectionLabeler { message ->
                    count++
                    MessageLabel("kind$count", if (message.sent) "out" else "in")
                }
            }
        }
        val recorder = recorder(
            connection = LabeledConnection(
                "wss://broker.example.com/stomp", "websocket", mapOf("Sec-WebSocket-Protocol" to listOf("v12.stomp")),
            ),
            labelers = listOf(labeler),
        )
        recorder.sent("a")
        // The caller's label stands, and the labeler is not asked.
        recorder.received("b", label = "CALLER")
        // The caller's name stands; the label is the labeler's.
        recorder.received("c", name = "caller-name")
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        val stored = messages(id)
        assertEquals(listOf("kind1", "CALLER", "kind2"), stored.map { it.label })
        assertEquals(listOf("out", null, "caller-name"), stored.map { it.name })
        assertEquals("v12.stomp", seen?.header("sec-websocket-protocol"))
    }

    @Test
    fun aLabelerThatThrowsLosesNoMessageAndIsNotAskedAgain() = runBlocking {
        var calls = 0
        val throwing = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = ConnectionLabeler {
                calls++
                if (calls == 2) error("boom") else MessageLabel("first")
            }
        }
        val brokenAtOpen = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection): ConnectionLabeler = error("no")
        }
        val fallback = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = ConnectionLabeler { MessageLabel("fallback") }
        }
        val recorder = recorder(labelers = listOf(brokenAtOpen, throwing, fallback))
        listOf("1", "2", "3").forEach { recorder.received(it) }
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        assertEquals(listOf("1", "2", "3"), messages(id).map { it.preview })
        assertEquals(listOf("first", "fallback", "fallback"), messages(id).map { it.label })
        assertEquals(2, calls)
    }

    @Test
    fun aLabelerWhoseToStringThrowsStillLosesNoMessage() = runBlocking {
        var calls = 0
        val hostile = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = object : ConnectionLabeler {
                override fun label(message: LabeledMessage): MessageLabel? {
                    calls++
                    error("boom")
                }
                override fun toString(): String = error("toString too")
            }
            override fun toString(): String = error("toString too")
        }
        val brokenAtOpen = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection): ConnectionLabeler = error("no")
            override fun toString(): String = error("toString too")
        }
        val empty = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = ConnectionLabeler { MessageLabel(null, null) }
        }
        val fallback = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = ConnectionLabeler { MessageLabel("fallback") }
        }
        val recorder = recorder(labelers = listOf(brokenAtOpen, hostile, empty, fallback))
        listOf("1", "2", "3").forEach { recorder.received(it) }
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        assertEquals(listOf("1", "2", "3"), messages(id).map { it.preview })
        // An empty MessageLabel leaves the message to the next labeler, like null does.
        assertEquals(listOf("fallback", "fallback", "fallback"), messages(id).map { it.label })
        assertEquals(1, calls)
    }

    @Test
    fun hostLabelersGoBeforeGraphQlWsAndOnlySeeACopyOfTheBytes() = runBlocking {
        val labeler = object : MessageLabeler {
            override fun forConnection(connection: LabeledConnection) = ConnectionLabeler { message ->
                message.bytes?.fill(0)
                if (message.text?.contains("\"next\"") == true) MessageLabel("host") else null
            }
        }
        val recorder = recorder(
            protocol = ConnectionProtocol.WEBSOCKET,
            insertRow = { repo.saveConnectionConnecting("wss://api.example.com/graphql", ConnectionProtocol.WEBSOCKET, emptyMap(), emptyList()) },
            labelers = listOf(labeler),
        )
        recorder.sent("""{"id":"1","type":"subscribe","payload":{"query":"subscription OnPrice { price }"}}""")
        recorder.received("""{"id":"1","type":"next","payload":{"data":{"price":1}}}""")
        recorder.received(byteArrayOf(1, 2, 3))
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!

        val stored = messages(id)
        assertEquals(listOf("subscribe", "host", null), stored.map { it.label })
        assertEquals(listOf<Byte>(1, 2, 3), stored[2].payload?.toList())
    }

    @Test
    fun timestampsNeverGoBackwardsAndOrderIsCallOrder() = runBlocking {
        val times = ArrayDeque(listOf(5_000L, 4_000L, 4_500L, 6_000L))
        val recorder = recorder(clock = { times.removeFirstOrNull() ?: 7_000L })
        listOf("a", "b", "c", "d").forEach { recorder.sent(it) }
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        val stored = messages(id)
        assertEquals(listOf("a", "b", "c", "d"), stored.map { it.preview })
        assertEquals(listOf(5_000L, 5_000L, 5_000L, 6_000L), stored.map { it.timestamp })
    }

    @Test
    fun afterTheEndCallsAreIgnored() = runBlocking {
        val recorder = recorder()
        recorder.sent("before")
        recorder.failed("IOException", "reset")
        recorder.sent("after")
        recorder.closed()
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        assertEquals(listOf("before"), messages(id).map { it.preview })
        val row = repo.dao.getEntriesById(listOf(id)).single()
        assertEquals("failed", row.status)
        assertEquals("IOException", row.errorType)
    }

    @Test
    fun aDeletedConnectionStopsItsRecorder() = runBlocking {
        val recorder = recorder()
        recorder.received("one")
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        repo.deleteTransaction(id)

        recorder.received("two")
        // The insert fails its foreign key, the recorder sees the row is gone and stops.
        assertNull(withTimeout(5_000) { recorder.awaitWritten() })
        recorder.received("three")
        assertTrue(messages(id).isEmpty())
        assertFalse(repo.dao.exists(id))
    }

    @Test
    fun payloadsAreCopiedAtTheCallAndCutAtTheCap() = runBlocking {
        val recorder = recorder()
        val buffer = ByteArray(8) { 1 }
        recorder.received(buffer, label = "PUBLISH", name = "sensors/temp")
        buffer.fill(9) // a client reusing its buffer
        recorder.received("x".repeat(CAP.toInt() + 1000))
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        val (binary, text) = messages(id)
        assertEquals(List(8) { 1.toByte() }, binary.payload?.toList())
        assertEquals("PUBLISH", binary.label)
        assertEquals("sensors/temp", binary.name)
        // Past the preview, so a file — holding only the first CAP bytes, and never called complete.
        assertEquals(CAP + 1000, text.size)
        assertEquals(CAP, repo.getBodyFile(text.bodyRef!!)!!.length())
        assertFalse(text.previewComplete)
    }

    @Test
    fun aUrlWithoutAHostIsKeptWhole() = runBlocking {
        val recorder = repo.openConnection("broker:1883", "mqtt", emptyMap(), emptyList(), scope)
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        val detail = repo.dao.getEntriesById(listOf(id)).single()
        assertEquals("mqtt", detail.protocol)
        val request = db.query("SELECT method, host, path FROM http_requests WHERE transactionId = ?", arrayOf(id))
            .use { c -> c.moveToFirst(); listOf(c.getString(0), c.getString(1), c.getString(2)) }
        assertEquals(listOf("MQTT", "broker:1883", ""), request)
    }

    @Test
    fun manyThreadsWithNoBatchWindowKeepEachThreadsOrder() = runBlocking {
        // No batch window, so the writer finds the queue empty and hands the flag back constantly —
        // the hand-off where a second writer could start.
        val inserts = java.util.concurrent.atomic.AtomicInteger()
        val recorder = recorder(
            insertRow = {
                inserts.incrementAndGet()
                repo.saveConnectionConnecting("mqtt://broker.example.com", "mqtt", emptyMap(), emptyList())
            },
            batchWindowMs = 0,
        )
        // Short pauses let the writer catch up and find the queue empty over and over: each time is
        // a hand-off, and the race needs thousands of them to show.
        val threads = (0 until 4).map { t ->
            Thread {
                val random = java.util.Random(t.toLong())
                repeat(250) { i ->
                    recorder.received("$t:$i")
                    java.util.concurrent.locks.LockSupport.parkNanos(random.nextInt(200_000).toLong())
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val id = withTimeout(10_000) { recorder.awaitWritten() }!!

        assertEquals(1, inserts.get())
        assertEquals(1, recorder.maxWriters.get())
        val stored = messages(id).map { it.preview!! }
        assertEquals(1000, stored.size)
        for (t in 0 until 4) {
            assertEquals((0 until 250).map { "$t:$it" }, stored.filter { it.startsWith("$t:") })
        }
    }

    @Test
    fun aCallAtTheHandOffNeverStartsASecondWriter() = runBlocking {
        // A long window keeps the writer the hand-off starts asleep while the test calls again.
        val recorder = recorder(batchWindowMs = 300)
        val handedOff = java.util.concurrent.CountDownLatch(1)
        recorder.afterDrainForTest = {
            if (handedOff.count > 0L) {
                recorder.afterDrainForTest = null
                // Lands exactly between a writer finding the queue empty and its coroutine ending.
                recorder.received("at the hand-off")
                handedOff.countDown()
            }
        }
        // The row insert is the first drain; its end is the hand-off.
        assertTrue(handedOff.await(5, java.util.concurrent.TimeUnit.SECONDS))
        Thread.sleep(50)
        // A broken hand-off has cleared the flag under the writer the call above started.
        recorder.received("after")
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        assertEquals(1, recorder.maxWriters.get())
        assertEquals(listOf("at the hand-off", "after"), messages(id).map { it.preview })
    }

    @Test
    fun aMessageOverTheByteBudgetStillGetsInWhenNothingIsHeld() = runBlocking {
        val recorder = recorder(maxQueuedBytes = 10)
        // Let the row insert go through, so nothing is held when the big message arrives.
        withTimeout(5_000) { recorder.awaitWritten() }
        recorder.received("x".repeat(100))
        recorder.closeFrame("received", 1000, "bye")
        val id = withTimeout(5_000) { recorder.awaitWritten() }!!
        assertEquals(listOf("text", "close"), messages(id).map { it.subtype })
    }

    private companion object {
        /** Twice the preview, so a capped payload still needs a file. */
        val CAP = BodyStorage.BODY_PREVIEW_SIZE * 2L
    }
}
