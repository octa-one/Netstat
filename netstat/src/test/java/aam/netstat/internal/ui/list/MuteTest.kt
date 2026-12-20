package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.payloadMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Muting a connection or a kind of message out of the timeline, and finding a frame by its
 * payload. The SQL reads the same key and label these build, so they are pinned here.
 */
class MuteTest {

    @Test
    fun `a mute is a filter, but never a scope`() {
        val muted = FilterState(mutedConnections = setOf("echo.websocket.org/"))
        assertTrue(muted.hasMutes())
        assertFalse(muted.isDefault())
        // A scope swaps the feed for one connection's messages; a mute must leave the feed a feed.
        assertFalse(muted.isScoped())
        assertEquals("-conn:echo.websocket.org · -msg:ka", muted.copy(mutedMessages = setOf("ka")).describe())
    }

    @Test
    fun `a connection is keyed by host and path, and shown without a bare slash`() {
        assertEquals("echo.websocket.org/", connectionKey("echo.websocket.org", "/"))
        assertEquals("echo.websocket.org", connectionDisplay("echo.websocket.org/"))
        assertEquals("api.example.com/ws/orders", connectionDisplay(connectionKey("api.example.com", "/ws/orders")))
        assertEquals("/", connectionDisplay("/"))
    }

    @Test
    fun `a message is labelled by its protocol's label, then its opcode or entry kind`() {
        assertEquals("ka", messageLabel(label = "ka", subtype = "text"))
        assertEquals("heartbeat", messageLabel(label = "heartbeat", subtype = "event"))
        assertEquals("comment", messageLabel(label = null, subtype = "comment"))
    }

    @Test
    fun `only a label that names a kind of message can be muted`() {
        listOf("ka", "next", "PINGREQ", "ping").forEach {
            assertTrue(it, isMutableLabel(it))
        }
        // Each of these is every message of its connection, or the one that says how it ended.
        listOf("text", "binary", "close", "event", "message", "", null).forEach {
            assertFalse(it.toString(), isMutableLabel(it))
        }
    }

    @Test
    fun `a payload hit is explained only when the title does not show it`() {
        val payload = "{\"type\":\"order\"}\n{\"id\":\"A-1042\",\"total\":12}"
        assertEquals(
            SearchMatch("payload", "{\"type\":\"order\"} {\"id\":\"A-1042\",\"total\":12}"),
            payloadMatch(payload, shown = "{\"type\":\"order\"}", query = "a-1042"),
        )
        assertNull(payloadMatch(payload, shown = "{\"type\":\"order\"}", query = "order"))
        // Matched on something other than the payload — an operation name, which is the title.
        assertNull(payloadMatch(payload, shown = "OnOrder", query = "OnOrder"))
        assertNull(payloadMatch(null, shown = "x", query = "y"))
    }

    @Test
    fun `a hit past what the title can show is explained too`() {
        // One line, as most JSON payloads are: the title is the whole of it, cut off on screen.
        val payload = "{\"\$schema\":\"/mediawiki/recentchange/1.0.0\",\"user\":\"Ada\"}"
        assertEquals("payload", payloadMatch(payload, shown = payload, query = "Ada")?.field)
        assertNull(payloadMatch(payload, shown = payload, query = "schema"))
    }

    @Test
    fun `a long path is shortened on its chip, keeping host and last segment`() {
        assertEquals("stream.wikimedia.org/…/recentchange", connectionChipLabel("stream.wikimedia.org/v2/stream/recentchange"))
        assertEquals("api.example.com/ws", connectionChipLabel("api.example.com/ws"))
        assertEquals("echo.websocket.org", connectionChipLabel("echo.websocket.org/"))
    }
}
