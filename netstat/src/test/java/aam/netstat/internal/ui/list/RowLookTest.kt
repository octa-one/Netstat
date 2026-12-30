package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which words a row puts where: what an entry is, what it carried, and what went wrong with it. */
class RowLookTest {

    private val data = ListPreviewData

    @Test
    fun aRequestReadsPathThenHostAndNumbers() {
        val look = rowLook(data.get200, scoped = false)
        assertEquals("GET", look.type)
        assertEquals("/api/v2/feed", look.title)
        assertEquals("api.example.com", look.place)
        assertEquals("142 ms · 24.0 KB", look.facts)
        assertNull(look.alert)
    }

    @Test
    fun aCutBodyIsNeverPresentedAsWhole() {
        fun size(truncated: Boolean, full: Long?) = rowLook(
            data.get200.copy(durationMs = null, responseSize = 1_048_576, responseTruncated = truncated, responseFullSize = full),
            scoped = false,
        ).facts
        assertEquals("1.0 MB", size(truncated = false, full = null))
        assertEquals("10.0 MB", size(truncated = true, full = 10_485_760))
        assertEquals("1.0 MB+", size(truncated = true, full = null))
        // Nothing came, or nothing was read: no size rather than a zero.
        assertEquals("142 ms", rowLook(data.get200.copy(responseSize = 0), scoped = false).facts)
    }

    @Test
    fun aFailureIsNamed() {
        val look = rowLook(data.failed, scoped = false)
        assertEquals("SocketTimeoutException", look.alert)
        assertEquals(RowTone.Error, look.alertTone)
    }

    @Test
    fun anHttpErrorSaysWhatTheCodeMeansAndWhy() {
        fun look(code: Int, body: String?) =
            rowLook(data.get200.copy(statusCode = code, status = "error", errorBody = body), scoped = false)
        val told = look(404, """{"code":7,"message":"No such user"}""")
        assertEquals("Not Found · No such user", told.alert)
        assertEquals(RowTone.Error, told.alertTone)
        assertNull(told.payload)
        // Said once when the server only repeats the code.
        assertEquals("Not Found", look(404, """{"error":"not_found"}""").alert)
        // No message in it: the body speaks for itself, beside the meaning.
        assertEquals("code 7", look(500, """{"code":7}""").said())
        assertEquals("upstream down", look(502, "upstream down").said())
        listOf(null, "", "{}", "<!doctype html><h1>404</h1>", "a" + 0.toChar(), "a" + 0xFFFD.toChar()).forEach {
            assertEquals("Not Found", look(404, it).alert)
            assertNull(it, look(404, it).payload)
        }
        assertEquals("HTTP error", look(599, null).alert)
        assertNull(rowLook(data.get200, scoped = false).alert)
    }

    @Test
    fun aRefusedGraphQlCallIsAnErrorNotAWarning() {
        val look = rowLook(data.gqlMutation.copy(statusCode = 400, status = "error"), scoped = false)
        assertEquals("Bad Request · 2 errors · UNAUTHENTICATED", look.alert)
        assertEquals(RowTone.Error, look.alertTone)
    }

    @Test
    fun aFailedConnectionNamesItsErrorToo() {
        val socket = data.frame.copy(parentId = null, type = "connection", status = "failed", errorType = "EOFException")
        assertEquals("EOFException", rowLook(socket, scoped = false).alert)
    }

    @Test
    fun graphQlErrorsWarnAndKeepTheDuration() {
        val look = rowLook(data.gqlMutation, scoped = false)
        assertEquals("GQL", look.type)
        assertEquals("SignIn", look.title)
        assertEquals("2 errors · UNAUTHENTICATED", look.alert)
        assertEquals(RowTone.Warn, look.alertTone)
        assertEquals("mutation · 88 ms · 1.2 KB", look.facts)
        // The error has a line of its own, so the host is still there; the endpoint is not repeated.
        assertEquals("api.example.com", look.place)
    }

    @Test
    fun tagsHaveALineOfTheirOwn() {
        val tagged = rowLook(data.post500, scoped = false)
        assertEquals("api.example.com", tagged.place)
        assertEquals(listOf("checkout", "write"), tagged.tags)
        val persisted = data.gqlQuery.copy(gqlPersisted = true, tags = "feed")
        // Not a tag, so not among them.
        assertEquals(listOf("feed"), rowLook(persisted, scoped = false).tags)
        assertTrue(rowLook(persisted, scoped = false).place.endsWith(" · persisted"))
        // A message's tags are its connection's, and its connection's row has them.
        assertTrue(rowLook(data.frame.copy(tags = "live"), scoped = false).tags.isEmpty())
    }

    @Test
    fun aMockedOperationLeavesItsSizeToTheDetails() {
        assertEquals("mutation · 88 ms", rowLook(data.gqlMutation.copy(mocked = true), scoped = false).facts)
        assertEquals("142 ms · 24.0 KB", rowLook(data.get200.copy(mocked = true), scoped = false).facts)
    }

    @Test
    fun aNamedMessageShowsItsNameItsPayloadAndItsKind() {
        val look = rowLook(mqtt(label = "PUBLISH", name = "prices/usd", preview = "{\n  \"bid\": 1\n}"), scoped = false)
        assertEquals("MQTT", look.type)
        assertEquals("prices/usd", look.title)
        assertEquals("bid 1", look.said())
        assertEquals("PUBLISH · 112 B", look.facts)
        assertEquals("api.example.com/ws/orders", look.place)
    }

    @Test
    fun aSocketAtTheRootIsTitledByItsHostOnce() {
        val socket = data.frame.copy(parentId = null, type = "connection", status = "open", path = "/", tags = "live")
        val look = rowLook(socket, scoped = false)
        assertEquals("api.example.com", look.title)
        assertEquals("", look.place)
        assertEquals(listOf("live"), look.tags)
        val named = rowLook(socket.copy(path = "/ws"), scoped = false)
        assertEquals("/ws", named.title)
        assertEquals("api.example.com", named.place)
    }

    @Test
    fun heartbeatsAreQuietAndDataIsNot() {
        fun muted(label: String, name: String? = null) =
            rowLook(mqtt(label = label, name = name, preview = null, subtype = "binary"), scoped = false).titleMuted
        assertTrue(muted("PINGREQ"))
        assertTrue(muted("pong"))
        assertFalse(muted("PUBLISH", "prices/usd"))
        // A subject that a host labelled "ping" is still a subject.
        assertFalse(muted("ping", "orders"))
    }

    @Test
    fun anUnnamedMessageIsTitledByItsKindOnce() {
        val look = rowLook(mqtt(label = "PINGREQ", preview = "[binary, 2 B]", subtype = "binary"), scoped = false)
        assertEquals("PINGREQ", look.title)
        assertNull(look.payload)
        // A heartbeat gets the shortest card: which connection it keeps alive is a long press away.
        assertEquals("", look.place)
        val other = rowLook(mqtt(label = "CONNACK", preview = "[binary, 4 B]", subtype = "binary"), scoped = false)
        assertEquals("api.example.com/ws/orders", other.place)
    }

    @Test
    fun aGraphQlWsPingSaysPingAndNotItsEnvelope() {
        val look = rowLook(data.gqlSubscription.copy(label = "ping", name = null, preview = "{\"type\":\"ping\"}"), scoped = false)
        assertEquals("ping", look.title)
        assertNull(look.payload)
    }

    @Test
    fun aGraphQlWsErrorIsAnAlertNotJustAKind() {
        val look = rowLook(data.gqlSubscription.copy(label = "error"), scoped = false)
        assertEquals("error", look.alert)
        assertEquals(RowTone.Warn, look.alertTone)
        assertEquals("112 B", look.facts)
        assertEquals(RowTone.Warn, rowLook(data.gqlSubscription.copy(label = "error"), scoped = true).typeTone)
    }

    @Test
    fun aMessageWithoutANameIsTitledByItsConnection() {
        val look = rowLook(data.frame, scoped = false)
        assertEquals("orders", look.title)
        assertEquals("event order.update", look.said())
        assertEquals("api.example.com/ws", look.place)
        // Nothing is found by its connection's name, so a search does not mark it.
        assertFalse(look.titleIsSearched)
        // At the root the host is the title, and is not said twice.
        val root = rowLook(data.frame.copy(path = "/"), scoped = false)
        assertEquals("api.example.com", root.title)
        assertEquals("", root.place)
        // Within one connection its name says nothing: the type and the payload are enough.
        val scoped = rowLook(data.frame, scoped = true)
        assertNull(scoped.title)
        assertEquals("event order.update", scoped.said())
        assertEquals("Binary frame", rowLook(data.frame.copy(subtype = "binary", preview = "[binary, 12 B]"), scoped = false).title)
    }

    @Test
    fun scopedTheTypeIsTheKindAndTheConnectionIsLeftOut() {
        val look = rowLook(data.gqlSubscription, scoped = true)
        assertEquals("next", look.type)
        assertEquals("OrderUpdates", look.title)
        assertEquals("112 B", look.facts)
        assertEquals("", look.place)
        // Nothing but its kind to say: the type goes back to the protocol.
        val ping = rowLook(mqtt(label = "PINGREQ", preview = "[binary, 2 B]", subtype = "binary"), scoped = true)
        assertEquals("MQTT", ping.type)
        assertEquals("PINGREQ", ping.title)
    }

    @Test
    fun onlyAnAbnormalCloseIsAnAlert() {
        assertTrue(rowLook(data.closeFrame, scoped = false).alert.orEmpty().startsWith("1006"))
        val normal = rowLook(data.closeFrame.copy(closeCode = 1000), scoped = false)
        assertNull(normal.alert)
        assertTrue(normal.facts.startsWith("1000"))
    }

    private fun RowLook.said() = payload?.text?.replace('\u00A0', ' ')

    private fun mqtt(label: String?, name: String? = null, preview: String?, subtype: String = "text") =
        data.frame.copy(protocol = "mqtt", kind = null, label = label, name = name, preview = preview, subtype = subtype)
}
