package aam.netstat.api

import aam.netstat.TestNetstat
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.ui.list.FilterState
import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** The public connection API, end to end: what a host's calls leave in the database and the feed. */
@RunWith(AndroidJUnit4::class)
class ConnectionApiTest {

    private val repo get() = TestNetstat.repo

    /** The connection row for [url], once it has reached [status]. */
    private fun awaitConnection(url: String, status: String): EntryEntity = runBlocking {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val row = repo.dao.getAllTransactionIds()
                .let { repo.dao.getEntriesById(it) }
                .filter { it.type == EntryType.CONNECTION }
                .firstOrNull { entry -> repo.dao.getHttpRequestsByTransactionIds(listOf(entry.id)).singleOrNull()?.url == url }
            if (row?.status == status) return@runBlocking row
            delay(50)
        }
        fail("no $status connection for $url")
        error("unreachable")
    }

    @Test
    fun aReportedSessionIsOneConnectionWithItsMessagesInOrder() = runBlocking {
        val url = "mqtt://broker.example.com:1883/session-a"
        val conn = Netstat.openConnection(url, " MQTT ", mapOf("Authorization" to listOf("Bearer secret"), "Client-Id" to listOf("c1")))
        assertTrue(conn.isRecording)
        conn.opened(0, mapOf("Session-Present" to listOf("0")))
        conn.sent(byteArrayOf(0x30, 0x0A), label = "PUBLISH", name = "sensors/temp")
        conn.received("""{"t":21.5}""", label = "PUBLISH", name = "sensors/temp")
        conn.received("ok")
        conn.closed(0, "disconnect")
        conn.sent("too late")

        val row = awaitConnection(url, "closed")
        // Normalised: trimmed and lower-cased, so the badge and the screens agree on one id.
        assertEquals("mqtt", row.protocol)
        assertEquals(0, row.closeCode)
        assertEquals("disconnect", row.closeReason)
        assertNotNull(row.closedAt)

        val request = repo.dao.getHttpRequestsByTransactionIds(listOf(row.id)).single()
        assertEquals("MQTT", request.method)
        assertEquals("broker.example.com", request.host)
        assertEquals("/session-a", request.path)
        assertTrue(request.headers, request.headers.contains("\"Authorization\":[\"**\"]"))
        assertFalse(request.headers, request.headers.contains("secret"))
        assertEquals(0, repo.dao.getHttpResponsesByTransactionIds(listOf(row.id)).single().statusCode)

        val messages = repo.dao.getMessagesByParentIds(listOf(row.id))
        assertEquals(listOf("sent", "received", "received"), messages.map { it.status })
        assertEquals(listOf("PUBLISH", "PUBLISH", null), messages.map { it.label })
        assertEquals(listOf("sensors/temp", "sensors/temp", null), messages.map { it.name })
        assertEquals(listOf<Byte>(0x30, 0x0A), messages[0].payload?.toList())

        // The feed sees a connection and its messages, whatever the protocol.
        val feed = feed()
        val connectionRow = feed.single { it.id == row.id }
        assertTrue(connectionRow.isConnection)
        assertEquals("MQTT", ConnectionWords.of(connectionRow.protocol).badge)
        val children = feed.filter { it.parentId == row.id }
        assertEquals(3, children.size)
        assertTrue(children.all { it.isFrame })
        assertEquals(3, repo.dao.getMessagesByParentIds(listOf(row.id)).size)
    }

    @Test
    fun aFailureEndsItWithTheError() {
        val url = "mqtt://broker.example.com/session-b"
        val conn = Netstat.openConnection(url, "mqtt")
        conn.failed(IOException("connection reset"))
        conn.closed()
        val row = awaitConnection(url, "failed")
        assertEquals("IOException", row.errorType)
        assertEquals("connection reset", row.errorMessage)
    }

    @Test
    fun headersAreCopiedWhenTheyAreReported() = runBlocking {
        val url = "mqtt://broker.example.com/session-c"
        val requestValues = mutableListOf("c1")
        val responseValues = mutableListOf("1")
        val conn = Netstat.openConnection(url, "mqtt", mapOf("Client-Id" to requestValues))
        conn.opened(responseHeaders = mapOf("Session-Present" to responseValues))
        // A host reusing its lists: the row is written later, by the writer, and must not see this.
        requestValues[0] = "changed"
        responseValues.clear()
        conn.closed()

        val row = awaitConnection(url, "closed")
        val request = repo.dao.getHttpRequestsByTransactionIds(listOf(row.id)).single()
        assertTrue(request.headers, request.headers.contains("\"Client-Id\":[\"c1\"]"))
        val response = repo.dao.getHttpResponsesByTransactionIds(listOf(row.id)).single()
        assertTrue(response.headers, response.headers.contains("\"Session-Present\":[\"1\"]"))
    }

    @Test
    fun aBareOpenIsRememberedAfterAFailure() = runBlocking {
        val url = "mqtt://broker.example.com/session-d"
        val conn = Netstat.openConnection(url, "mqtt")
        conn.opened()
        conn.failed(object : IOException("dropped") {})
        val row = awaitConnection(url, "failed")
        // The response row is what tells the screen it got as far as open, once the status is gone.
        assertEquals(0, repo.dao.getHttpResponsesByTransactionIds(listOf(row.id)).single().statusCode)
        // An anonymous exception class has no simple name; its binary name stands in.
        assertTrue(row.errorType.orEmpty(), row.errorType.orEmpty().startsWith("aam.netstat.api.ConnectionApiTest"))
    }

    @Test
    fun whilePausedNothingIsRecorded() {
        Netstat.isPaused = true
        try {
            val conn = Netstat.openConnection("mqtt://broker.example.com/paused", "mqtt")
            assertFalse(conn.isRecording)
            // Accepted and ignored, never thrown.
            conn.opened()
            conn.sent("x")
            conn.closed()
        } finally {
            Netstat.isPaused = false
        }
    }

    @Test
    fun aBurstIsStoredWholeAndInCallOrderBeforeTheClose() = runBlocking {
        val url = "mqtt://broker.example.com/burst"
        val conn = Netstat.openConnection(url, "mqtt")
        conn.opened()
        // Faster than the writer drains: one call after another from one thread, as a busy client does.
        repeat(BURST) { i -> if (i % 2 == 0) conn.sent("m$i") else conn.received("m$i") }
        conn.closed(1000, "done")

        // The close is queued behind every message, so a closed row has all of them.
        val row = awaitConnection(url, "closed")
        val messages = repo.dao.getMessagesByParentIds(listOf(row.id))
        assertEquals(List(BURST) { "m$it" }, messages.map { it.preview })
        assertEquals(List(BURST) { if (it % 2 == 0) "sent" else "received" }, messages.map { it.status })
        // Null when none were dropped.
        assertEquals(0, row.droppedMessages ?: 0)
    }

    @Test
    fun aConfiguredLabelerNamesWhatTheHostLeftUnlabelled() = runBlocking {
        val url = "demo://broker.example.com/labelled"
        val conn = Netstat.openConnection(url, LABELLED_PROTOCOL, mapOf("Client-Id" to listOf("c9")))
        conn.sent("SUB orders")
        conn.received("MSG orders 1")
        conn.received("MSG orders 2", label = "mine")
        conn.received("noise")
        conn.closed()

        val row = awaitConnection(url, "closed")
        val messages = repo.dao.getMessagesByParentIds(listOf(row.id))
        assertEquals(listOf("SUB", "MSG", "mine", null), messages.map { it.label })
        // A caller's label stops the labelers; a caller's name would win too, and there is none here.
        assertEquals(listOf("orders", "orders", null, null), messages.map { it.name })
        assertEquals(listOf(LABELLED_PROTOCOL to "c9"), seenConnections.filter { it.first == LABELLED_PROTOCOL })
    }

    @Test
    fun responseHeadersAreRedactedToo() = runBlocking {
        val url = "mqtt://broker.example.com/redacted-response"
        val conn = Netstat.openConnection(url, "mqtt")
        conn.opened(0, mapOf("authorization" to listOf("Bearer echoed"), "Session-Present" to listOf("1")))
        conn.closed()

        val row = awaitConnection(url, "closed")
        val response = repo.dao.getHttpResponsesByTransactionIds(listOf(row.id)).single()
        // Matched in any case, as on HTTP rows.
        assertTrue(response.headers, response.headers.contains("\"authorization\":[\"**\"]"))
        assertFalse(response.headers, response.headers.contains("echoed"))
        assertTrue(response.headers, response.headers.contains("\"Session-Present\":[\"1\"]"))
    }

    @Test
    fun aBlankProtocolIsStoredAsUnknown() = runBlocking {
        val url = "x://broker.example.com/blank"
        Netstat.openConnection(url, "  ").closed()
        assertEquals("unknown", awaitConnection(url, "closed").protocol)
    }

    @Test
    fun aConnectionOpenedInsideWithTagsCarriesThem() = runBlocking {
        val url = "mqtt://broker.example.com/tagged"
        Netstat.withTags("checkout") { Netstat.openConnection(url, "mqtt").closed() }
        val row = awaitConnection(url, "closed")
        assertEquals(listOf("checkout"), repo.dao.getTagsByTransactionIds(listOf(row.id)).map { it.tag })
    }

    private suspend fun feed() =
        (repo.getFilteredTransactionsPaged(FilterState())
            .load(PagingSource.LoadParams.Refresh(key = null, loadSize = 500, placeholdersEnabled = false))
            as PagingSource.LoadResult.Page).data

    companion object {
        private const val BURST = 500
        private const val LABELLED_PROTOCOL = TestNetstat.LABELLED_PROTOCOL
        private val seenConnections get() = TestNetstat.seenConnections

        @JvmStatic
        @BeforeClass
        fun initNetstat() = TestNetstat.ensureInitialized()
    }
}
