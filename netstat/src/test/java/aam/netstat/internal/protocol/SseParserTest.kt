package aam.netstat.internal.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SSE parser runs on bytes as they arrive off a socket, so most of what can go wrong is about
 * boundaries: a line split across two reads, a multi-byte character split across two reads, a
 * stream that ends without its terminating blank line.
 */
class SseParserTest {

    private fun parse(wire: String, chunkSize: Int = Int.MAX_VALUE): List<SseEvent> {
        val parser = SseParser { 0L }
        val bytes = wire.toByteArray(Charsets.UTF_8)
        val out = mutableListOf<SseEvent>()
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(chunkSize, bytes.size - offset)
            out += parser.feed(bytes, offset, length)
            offset += length
        }
        out += parser.finish()
        return out
    }

    @Test
    fun `joins data lines and dispatches on the blank line`() {
        val events = parse("event: token\ndata: hello\ndata: world\n\n")
        assertEquals(1, events.size)
        assertEquals(SseEvent.Kind.Event, events[0].kind)
        assertEquals("token", events[0].name)
        assertEquals("hello\nworld", events[0].data)
    }

    @Test
    fun `an unnamed event keeps a null name rather than inventing message`() {
        val events = parse("data: {\"a\":1}\n\n")
        assertEquals(1, events.size)
        assertNull(events[0].name)
    }

    @Test
    fun `id sets the last-event-id for the events that follow`() {
        val events = parse("id: 41\ndata: a\n\ndata: b\n\n")
        assertEquals(listOf("41", "41"), events.map { it.id })
    }

    @Test
    fun `comments and retry are their own entries`() {
        val events = parse(": keep-alive\nretry: 3000\ndata: a\n\n")
        assertEquals(
            listOf(SseEvent.Kind.Comment, SseEvent.Kind.Retry, SseEvent.Kind.Event),
            events.map { it.kind },
        )
        assertEquals("keep-alive", events[0].data)
        assertEquals(3000L, events[1].retryMs)
    }

    @Test
    fun `a comment does not dispatch the event being assembled`() {
        val events = parse("data: a\n: ping\ndata: b\n\n")
        val dispatched = events.filter { it.kind == SseEvent.Kind.Event }
        assertEquals(1, dispatched.size)
        assertEquals("a\nb", dispatched[0].data)
    }

    @Test
    fun `the same stream parses identically one byte at a time`() {
        val wire = "event: token\ndata: hello\n\nevent: token\ndata: world\n\n"
        val whole = parse(wire).map { it.kind to it.data }
        val dribbled = parse(wire, chunkSize = 1).map { it.kind to it.data }
        assertEquals(whole, dribbled)
    }

    @Test
    fun `a multi-byte character split across two reads is not corrupted`() {
        val wire = "data: привет\n\n"
        val events = parse(wire, chunkSize = 3)
        assertEquals(1, events.size)
        assertEquals("привет", events[0].data)
    }

    @Test
    fun `crlf and bare cr both terminate a line`() {
        assertEquals("a", parse("data: a\r\n\r\n").single().data)
        assertEquals("a", parse("data: a\r\r").single().data)
    }

    @Test
    fun `an event left without its blank line is still reported on finish`() {
        val events = parse("event: token\ndata: truncated")
        assertEquals(1, events.size)
        assertEquals("truncated", events[0].data)
    }

    @Test
    fun `the space after the colon is optional and only one is dropped`() {
        assertEquals("a", parse("data:a\n\n").single().data)
        assertEquals(" a", parse("data:  a\n\n").single().data)
    }

    @Test
    fun `each entry reports the bytes it occupied, not the bytes of the read`() {
        val events = parse("data: ab\n\ndata: cdef\n\n")
        // "data: ab\n" is 9 bytes plus the 1-byte blank line that dispatched it.
        assertEquals(10L, events[0].byteSize)
        assertEquals(12L, events[1].byteSize)
    }

    @Test
    fun `unknown fields are ignored without dispatching`() {
        val events = parse("nonsense: x\ndata: a\n\n")
        assertEquals(1, events.size)
        assertEquals("a", events[0].data)
    }

    @Test
    fun `isEventStream ignores parameters and case`() {
        assertTrue(isEventStream("text/event-stream"))
        assertTrue(isEventStream("Text/Event-Stream; charset=utf-8"))
        assertTrue(!isEventStream("application/json"))
        assertTrue(!isEventStream(null))
    }
}
