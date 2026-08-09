package aam.netstat.internal.protocol

/**
 * One entry of design 3L's scoped stream list. Comments and `retry:` are not events in the
 * server-sent-events sense — the spec dispatches neither — but they are the only visible sign of a
 * keep-alive or a reconnect instruction, so the inspector records them as their own rows.
 */
internal data class SseEvent(
    val kind: Kind,
    /** The `event:` field. Null means the stream did not name it (the spec's implicit "message"). */
    val name: String?,
    /** The `id:` field, i.e. the last-event-id this event sets. */
    val id: String?,
    /** Joined `data:` lines for [Kind.Event], the comment text for [Kind.Comment]. */
    val data: String,
    /** Milliseconds from a `retry:` field, only on [Kind.Retry]. */
    val retryMs: Long?,
    /** Bytes this entry occupied on the wire, including its field names and line breaks. */
    val byteSize: Long,
    val timestamp: Long,
) {
    internal enum class Kind { Event, Comment, Retry }
}

/**
 * Incremental `text/event-stream` parser (WHATWG EventSource wire format).
 *
 * Feeds arrive in whatever chunks the socket produced, so lines and even multi-byte characters can
 * straddle a chunk boundary; the parser keeps a byte-level carry rather than decoding per chunk.
 * It never holds more than the event being assembled — a stream open for hours costs the size of
 * its largest single event, not of everything that came through.
 */
internal class SseParser(private val clock: () -> Long = System::currentTimeMillis) {

    /** Bytes of one event beyond which the data is truncated — a stuck stream cannot exhaust RAM. */
    private val maxEventBytes = 256 * 1024

    private val carry = StringBuilder()
    private val data = StringBuilder()
    private var eventName: String? = null
    private var lastId: String? = null
    private var eventBytes = 0L
    private var pendingEvent = false

    /** True once any field line has been seen — distinguishes "no data yet" from "not SSE". */
    var sawAnyField = false
        private set

    /**
     * Decodes [length] bytes of [chunk] and returns whatever entries they completed.
     *
     * The chunk is decoded as UTF-8 with the incomplete tail carried over, so a character split
     * across two reads is not replaced by U+FFFD.
     */
    fun feed(chunk: ByteArray, offset: Int = 0, length: Int = chunk.size): List<SseEvent> {
        if (length <= 0) return emptyList()
        carry.append(decodeUtf8Carry(chunk, offset, length))
        return drainLines()
    }

    /**
     * Flushes an event the stream left without its terminating blank line — a connection dropped
     * mid-event still shows what did arrive rather than silently discarding it.
     */
    fun finish(): List<SseEvent> {
        val events = mutableListOf<SseEvent>()
        if (carry.isNotEmpty()) {
            val line = carry.toString()
            carry.setLength(0)
            consumeLine(line, terminator = 0, out = events)
        }
        dispatch(events)
        return events
    }

    // --- internals ---

    private val pendingBytes = ByteArray(4)
    private var pendingByteCount = 0

    /**
     * UTF-8 decode that holds back a trailing incomplete sequence for the next chunk. Only the
     * final 1-3 bytes can be incomplete, so the check walks back from the end.
     */
    private fun decodeUtf8Carry(chunk: ByteArray, offset: Int, length: Int): String {
        val combined = if (pendingByteCount > 0) {
            ByteArray(pendingByteCount + length).also {
                pendingBytes.copyInto(it, 0, 0, pendingByteCount)
                chunk.copyInto(it, pendingByteCount, offset, offset + length)
            }
        } else {
            chunk.copyOfRange(offset, offset + length)
        }
        pendingByteCount = 0

        var complete = combined.size
        var back = 0
        while (back < 3 && complete - 1 - back >= 0) {
            val b = combined[complete - 1 - back].toInt() and 0xFF
            if (b < 0x80) break // ASCII: nothing pending
            if (b in 0xC0..0xFF) {
                // Lead byte: keep the sequence back for the next chunk when it is short.
                val needed = when {
                    b >= 0xF0 -> 4
                    b >= 0xE0 -> 3
                    else -> 2
                }
                if (back + 1 < needed) {
                    complete -= (back + 1)
                    System.arraycopy(combined, complete, pendingBytes, 0, back + 1)
                    pendingByteCount = back + 1
                }
                break
            }
            back++
        }
        return String(combined, 0, complete, Charsets.UTF_8)
    }

    private fun drainLines(): List<SseEvent> {
        val events = mutableListOf<SseEvent>()
        while (true) {
            val breakAt = carry.indexOfLineBreak()
            if (breakAt < 0) break
            val line = carry.substring(0, breakAt)
            // A lone \r at the very end may be the first half of \r\n — wait for the next chunk.
            val isCr = carry[breakAt] == '\r'
            if (isCr && breakAt + 1 >= carry.length) break
            val skip = if (isCr && carry[breakAt + 1] == '\n') 2 else 1
            carry.delete(0, breakAt + skip)
            consumeLine(line, terminator = skip, out = events)
        }
        // A single event must not grow without bound if the server never sends a blank line.
        if (data.length > maxEventBytes) data.setLength(maxEventBytes)
        return events
    }

    /**
     * [terminator] is the length of the line break that ended [line], so each entry's reported size
     * is the bytes it actually occupied on the wire rather than the size of the read that carried it
     * (one read routinely delivers several entries, and one entry can span several reads).
     */
    private fun consumeLine(line: String, terminator: Int, out: MutableList<SseEvent>) {
        eventBytes += line.toByteArray(Charsets.UTF_8).size + terminator
        when {
            // A blank line with nothing pending is padding between entries, not the start of the
            // next one — its bytes must not be billed to whatever arrives after it.
            line.isEmpty() -> if (pendingEvent) dispatch(out) else eventBytes = 0
            line.startsWith(":") -> {
                sawAnyField = true
                out += entry(SseEvent.Kind.Comment, name = null, data = line.drop(1).trim(), retryMs = null)
            }
            else -> {
                sawAnyField = true
                val colon = line.indexOf(':')
                val field = if (colon < 0) line else line.substring(0, colon)
                val value = if (colon < 0) "" else line.substring(colon + 1).removePrefix(" ")
                when (field) {
                    "event" -> { eventName = value; pendingEvent = true }
                    "data" -> {
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(value)
                        pendingEvent = true
                    }
                    "id" -> { lastId = value; pendingEvent = true }
                    "retry" -> value.toLongOrNull()?.let { ms ->
                        out += entry(SseEvent.Kind.Retry, name = null, data = "$ms ms", retryMs = ms)
                    }
                    // Unknown fields are ignored by the spec, and by us.
                }
            }
        }
    }

    private fun dispatch(out: MutableList<SseEvent>) {
        if (!pendingEvent) return
        out += entry(SseEvent.Kind.Event, name = eventName, data = data.toString(), retryMs = null)
        data.setLength(0)
        eventName = null
        pendingEvent = false
    }

    private fun entry(kind: SseEvent.Kind, name: String?, data: String, retryMs: Long?): SseEvent {
        val size = eventBytes
        eventBytes = 0
        return SseEvent(
            kind = kind,
            name = name,
            id = lastId.takeIf { kind == SseEvent.Kind.Event },
            data = data,
            retryMs = retryMs,
            byteSize = size,
            timestamp = clock(),
        )
    }

    private fun StringBuilder.indexOfLineBreak(): Int {
        for (i in indices) {
            val c = this[i]
            if (c == '\n' || c == '\r') return i
        }
        return -1
    }
}

/**
 * `text/event-stream` — the only content type the streaming capture path claims. Public to the
 * library group so every transport adapter decides this the same way as the core does.
 */
@androidx.annotation.RestrictTo(androidx.annotation.RestrictTo.Scope.LIBRARY_GROUP)
fun isEventStream(contentType: String?): Boolean =
    contentType.orEmpty().substringBefore(';').trim().equals("text/event-stream", ignoreCase = true)
