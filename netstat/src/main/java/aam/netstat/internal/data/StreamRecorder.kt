package aam.netstat.internal.data

import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.TransactionDao
import aam.netstat.internal.protocol.SseEvent
import aam.netstat.internal.protocol.SseParser
import androidx.annotation.RestrictTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records one `text/event-stream` response as it arrives: appends the raw bytes to the body file so
 * the Raw / Hex views and the text search see the whole stream, and parses them into the
 * entries design 3L lists.
 *
 * The transport adapter only has to hand over bytes — the SSE grammar, the batching and the
 * progress counters live here so a second adapter gets all of it for free.
 *
 * Entries are held until [bind] supplies the transaction id, because a stream starts producing
 * before its row has been inserted.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class StreamRecorder internal constructor(
    private val dao: TransactionDao,
    private val scope: CoroutineScope,
    private val appender: BodyStorage.Appender,
    private val flushIntervalMs: Long = 400L,
    private val maxBufferSize: Int = 60,
) {
    private val parser = SseParser()
    private val mutex = Mutex()
    private val buffer = mutableListOf<SseEvent>()

    @Volatile
    private var transactionId: Long? = null

    @Volatile
    private var running = true

    /** Events committed so far — what the list row's "128 events" reads. */
    @Volatile
    var eventCount: Int = 0
        private set

    /** The ref of the growing body file; the transaction row points at it from the start. */
    val bodyRef: String get() = appender.ref

    val bytesWritten: Long get() = appender.size

    /** First bytes of the stream, for the row preview — null until something arrives. */
    fun preview(): String? = appender.preview()

    init {
        scope.launch {
            while (running) {
                delay(flushIntervalMs)
                flush()
            }
        }
    }

    /** Attaches the recorder to its row; entries recorded before this land as soon as it is called. */
    fun bind(id: Long) {
        transactionId = id
        scope.launch { flush() }
    }

    /**
     * Feeds [length] bytes read off the wire. Called from the thread reading the response body, so
     * it does the cheap work (file append + parse) inline and defers all database work.
     */
    fun onBytes(data: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        appender.write(data, offset, length)
        val events = runCatching { parser.feed(data, offset, length) }.getOrDefault(emptyList())
        if (events.isEmpty()) return
        scope.launch {
            mutex.withLock {
                buffer += events
                if (buffer.size >= maxBufferSize) flushLocked()
            }
        }
    }

    /**
     * The stream ended — exhausted, closed by the app, or failed. Flushes the trailing event the
     * server left without its blank line and stamps the row's end time.
     */
    fun onEnd(closedAt: Long = System.currentTimeMillis()) {
        if (!running) return
        running = false
        val trailing = runCatching { parser.finish() }.getOrDefault(emptyList())
        appender.flush()
        appender.close()
        scope.launch {
            mutex.withLock {
                buffer += trailing
                flushLocked()
            }
            transactionId?.let { id ->
                runCatching { dao.updateClosedAt(id, closedAt) }
            }
        }
    }

    suspend fun flush() {
        mutex.withLock { flushLocked() }
    }

    private suspend fun flushLocked() {
        val id = transactionId ?: return
        // Even with no new events the file has grown, and the row's size is what the list shows.
        appender.flush()
        runCatching { dao.updateResponseSize(id, appender.size) }
        if (buffer.isEmpty()) return
        val batch = buffer.map { it.toEntity(id) }
        buffer.clear()
        runCatching {
            dao.insertEntries(batch)
            eventCount += batch.size
            dao.updateEventCount(id, eventCount)
        }
    }

    private fun SseEvent.toEntity(parent: Long) = EntryEntity(
        parentId = parent,
        type = EntryType.SSE_EVENT,
        timestamp = timestamp,
        // Events only ever arrive; the direction column carries that uniformly with frames.
        status = "received",
        subtype = when (kind) {
            SseEvent.Kind.Event -> "event"
            SseEvent.Kind.Comment -> "comment"
            SseEvent.Kind.Retry -> "retry"
        },
        eventName = name,
        eventId = id,
        preview = data.take(BodyStorage.BODY_PREVIEW_SIZE),
        size = byteSize,
        retryMs = retryMs,
    )
}
