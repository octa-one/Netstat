package aam.netstat.internal.data

import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.EntryEntity
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.TransactionDao
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.api.ConnectionLabeler
import aam.netstat.api.LabeledConnection
import aam.netstat.api.LabeledMessage
import aam.netstat.api.MessageLabel
import aam.netstat.api.MessageLabeler
import aam.netstat.internal.protocol.GraphQlWsLabeler
import aam.netstat.internal.util.runSuspendCatching
import android.util.Log
import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Records one long-lived connection — its row, its lifecycle and its messages — from calls made on
 * whatever threads the client library uses.
 *
 * **One queue, one writer.** Every call is stamped and queued in a single critical section, and one
 * coroutine at a time drains the queue in order, so what is stored is the order the calls were made
 * in. The version this replaced launched a coroutine per frame on a multi-threaded scope; a burst of
 * 200 frames landed shuffled (`CaptureAccuracyTest.everyFrameBeforeTheCloseIsStoredInOrder`), and a
 * graphql-ws `next` could be decorated before the `subscribe` that names it. Timestamps never go
 * backwards (`max(now, last)`), and rows inserted in queue order get rising ids, which the queries
 * use to break a tie within one millisecond.
 *
 * **No caller ever waits.** Nothing here blocks or throws: a write that fails is dropped, as the
 * capture paths drop theirs, because an inspector must not take its host down. Payload bytes are
 * copied at the call, capped at [maxPayloadBytes] — the libraries that would call this (OkHttp,
 * MQTT and Netty clients) reuse their buffers.
 *
 * **Bounded.** A writer that falls behind holds the queue in memory, so the queue has a budget in
 * bytes and in messages. Past it a *message* is dropped and counted ([EntryEntity.droppedMessages],
 * so the connection's screen can say the list is incomplete). Lifecycle calls and close frames are
 * never dropped, because a socket that never closes in the database is worse than one with a gap,
 * and with nothing held one message is always admitted, however large.
 *
 * **Stops when its row is gone.** Clear all, or deleting the connection, cascades its messages
 * away; the next insert then fails its foreign key, and the recorder stops rather than retrying
 * forever. The first terminal call ([closed] / [failed]) ends it as well: later calls are ignored.
 *
 * The drain waits [batchWindowMs] before taking messages, so a chatty connection is written (and
 * the open list re-queried) a few times a second rather than per message. There is no timer: a
 * recorder with nothing queued has no coroutine at all.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class ConnectionRecorder internal constructor(
    private val dao: TransactionDao,
    private val bodyStorage: BodyStorage,
    private val scope: CoroutineScope,
    private val protocol: String,
    /** Inserts the connection's row and returns its id; run once, by the writer, before anything else. */
    private val insertRow: suspend () -> Long,
    private val maxPayloadBytes: Long,
    private val maxQueuedBytes: Long = DEFAULT_MAX_QUEUED_BYTES,
    private val maxQueuedMessages: Int = DEFAULT_MAX_QUEUED_MESSAGES,
    private val batchWindowMs: Long = DEFAULT_BATCH_WINDOW_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    /** What a labeler is told about this connection. */
    private val connection: LabeledConnection = LabeledConnection("", protocol, emptyMap()),
    /** The host's labelers (`NetstatConfig.messageLabelers`), asked before the built-in graphql-ws one. */
    private val labelers: List<MessageLabeler> = emptyList(),
    private val redactor: Redactor? = null,
    private val onStored: () -> Unit = {},
) {
    private sealed class Op {
        class Message(
            val timestamp: Long,
            val direction: String,
            val subtype: String,
            val text: String?,
            val bytes: ByteArray?,
            /** The payload's size on the wire, which [bytes] / [text] may have been cut short of. */
            val wireSize: Long,
            val label: String?,
            val name: String?,
            /** What it holds in memory until written, against [maxQueuedBytes]. */
            val cost: Long,
            val closeCode: Int? = null,
            val closeReason: String? = null,
        ) : Op()

        class Write(val terminal: Boolean, val block: suspend (id: Long) -> Unit) : Op()
    }

    private val lock = Any()
    private val queue = ArrayDeque<Op>()
    /** Messages held in memory: queued, plus the batch being written — that is memory too. */
    private var queuedBytes = 0L
    private var queuedMessages = 0
    private var draining = false
    private var ended = false
    private var gone = false
    private var lastTimestamp = 0L
    private var dropped = 0
    private var droppedWritten = 0

    /** Touched only by the writer, which is one coroutine at a time. */
    private var rowId: Long? = null
    private var rowFailed = false
    private var markedGraphQl = false
    /** This connection's labelers, built on the first message; one that throws is removed. */
    private var labelChain: MutableList<ConnectionLabeler>? = null
    private val graphQlWs = if (protocol == ConnectionProtocol.WEBSOCKET) GraphQlWsLabeler() else null
    private val insertedId = CompletableDeferred<Long?>()
    private val stopped = CompletableDeferred<Unit>()

    // Everything the writer touches is declared above `init`, which launches the first writer: a
    // field initialised below it can still be null when that coroutine reads it.
    /** Test seam (`ConnectionRecorderTest`): runs at the hand-off, after a drain returns. */
    @VisibleForTesting
    internal var afterDrainForTest: (() -> Unit)? = null

    private val writers = AtomicInteger()

    /** Most writers ever running at once — 1, or the hand-off is broken. */
    @VisibleForTesting
    internal val maxWriters: AtomicInteger = AtomicInteger()

    init {
        // The row exists from the moment the connection is opened, so one that never gets further
        // still has something to fail on.
        enqueueWrite(terminal = false) { }
    }

    /** A message the app sent. [label] is what kind of message it is; [name] what it is about. */
    public fun sent(text: String, label: String? = null, name: String? = null) {
        message("sent", "text", text, null, label, name)
    }

    public fun sent(bytes: ByteArray, label: String? = null, name: String? = null) {
        message("sent", "binary", null, bytes, label, name)
    }

    public fun received(text: String, label: String? = null, name: String? = null) {
        message("received", "text", text, null, label, name)
    }

    public fun received(bytes: ByteArray, label: String? = null, name: String? = null) {
        message("received", "binary", null, bytes, label, name)
    }

    /** A WebSocket close frame, which carries a code and a reason rather than a payload. */
    public fun closeFrame(direction: String, code: Int, reason: String?) {
        // Never dropped: it is how the socket ended, and it holds no payload.
        enqueueMessage(0L, always = true) { ts ->
            Op.Message(ts, direction, "close", null, null, 0L, null, null, 0L, code, reason.orEmpty())
        }
    }

    /**
     * Runs [block] against the row, in order with everything else. For what only the adapter knows
     * how to write — a handshake with its TLS details, a status change. Never dropped.
     */
    public fun write(block: suspend (id: Long) -> Unit) {
        enqueueWrite(terminal = false, block = block)
    }

    /**
     * The connection ended normally. [code] and [reason] are how a protocol whose close is not a
     * message of its own says why (a WebSocket's is a close frame — [closeFrame]).
     */
    public fun closed(closedAt: Long = clock(), code: Int? = null, reason: String? = null) {
        enqueueWrite(terminal = true) { id ->
            if (code != null || reason != null) dao.updateCloseDetails(id, code, reason)
            dao.updateClosed(id, STATUS_CLOSED, closedAt)
        }
    }

    /**
     * The connection failed. [before] runs first — a handshake response that came with the
     * failure, say — so the row is complete before it is terminal.
     */
    public fun failed(
        errorType: String?,
        errorMessage: String?,
        closedAt: Long = clock(),
        before: (suspend (id: Long) -> Unit)? = null,
    ) {
        enqueueWrite(terminal = true) { id ->
            before?.let { runSuspendCatching { it(id) } }
            dao.updateError(id, errorType, errorMessage)
            dao.updateClosed(id, STATUS_FAILED, closedAt)
        }
    }

    /** The row's id once inserted, after everything queued so far is written. Null if it never was. */
    internal suspend fun awaitWritten(): Long? {
        val done = CompletableDeferred<Unit>()
        if (!enqueueWrite(terminal = false, afterEnd = true) { done.complete(Unit) }) return null
        val rowId = insertedId.await() ?: return null
        // A recorder that stops drops its queue, this marker included.
        return select {
            done.onAwait { rowId }
            stopped.onAwait { null }
        }
    }

    private fun message(direction: String, subtype: String, text: String?, bytes: ByteArray?, label: String?, name: String?) {
        // Copied, and cut, here on the caller's thread: the caller may reuse the array the moment
        // this returns. Text is immutable, so only an oversized string is cut.
        val wireSize: Long
        val keptText: String?
        val keptBytes: ByteArray?
        if (bytes != null) {
            wireSize = bytes.size.toLong()
            keptText = null
            keptBytes = bytes.copyOf(minOf(bytes.size.toLong(), maxPayloadBytes).toInt())
        } else {
            val whole = text.orEmpty()
            wireSize = utf8Length(whole)
            keptText = if (wireSize > maxPayloadBytes) utf8Prefix(whole, maxPayloadBytes) else whole
            keptBytes = null
        }
        val cost = keptBytes?.size?.toLong() ?: (keptText!!.length * 2L)
        enqueueMessage(cost) { ts -> Op.Message(ts, direction, subtype, keptText, keptBytes, wireSize, label, name, cost) }
    }

    private inline fun enqueueMessage(cost: Long, always: Boolean = false, build: (timestamp: Long) -> Op.Message) {
        val start: Boolean
        synchronized(lock) {
            if (ended || gone) return
            // With nothing held, one message is always let in, however big: the budget bounds what
            // piles up, not the size of a single message (which maxPayloadBytes already caps).
            val overBudget = queuedMessages >= maxQueuedMessages || queuedBytes + cost > maxQueuedBytes
            if (!always && queuedMessages > 0 && overBudget) {
                dropped++
                return
            }
            lastTimestamp = maxOf(clock(), lastTimestamp)
            queue.addLast(build(lastTimestamp))
            queuedBytes += cost
            queuedMessages++
            start = !draining
            draining = true
        }
        if (start) launchDrain()
    }

    private fun enqueueWrite(
        terminal: Boolean,
        afterEnd: Boolean = false,
        block: suspend (id: Long) -> Unit,
    ): Boolean {
        val start: Boolean
        synchronized(lock) {
            if (gone || (ended && !afterEnd)) return false
            if (terminal) ended = true
            queue.addLast(Op.Write(terminal, block))
            start = !draining
            draining = true
        }
        if (start) launchDrain()
        return true
    }

    private fun launchDrain() {
        scope.launch {
            maxWriters.accumulateAndGet(writers.incrementAndGet(), ::maxOf)
            // drain() hands the flag back itself, under the lock, in the same section that finds the
            // queue empty. Clearing it again here would race: a call landing between the two would
            // start a second writer, and the next call a third — out-of-order commits, and two
            // inserts of the row. So only a drain that threw (a failed write is caught inside, so in
            // practice a cancelled scope) gives the flag back here.
            var finished = false
            try {
                drain()
                finished = true
            } finally {
                writers.decrementAndGet()
                afterDrainForTest?.invoke()
                if (!finished) synchronized(lock) { draining = false }
            }
        }
    }

    private suspend fun drain() {
        while (true) {
            val coalesce = synchronized(lock) { queue.firstOrNull() is Op.Message }
            if (coalesce && batchWindowMs > 0) delay(batchWindowMs)
            // Counted drops are written before the writer can hand the flag back, so none is left
            // unwritten once the queue is empty.
            writeDropped()
            val batch = synchronized(lock) {
                if (queue.isEmpty()) {
                    // A drop counted since writeDropped() above goes round once more.
                    if (gone || rowId == null || dropped == droppedWritten) {
                        draining = false
                        return
                    }
                    return@synchronized null
                }
                val taken = queue.toList()
                queue.clear()
                taken
            } ?: continue
            process(batch)
            val messages = batch.filterIsInstance<Op.Message>()
            synchronized(lock) {
                if (!gone) {
                    queuedBytes -= messages.sumOf { it.cost }
                    queuedMessages -= messages.size
                }
            }
        }
    }

    private suspend fun process(batch: List<Op>) {
        val id = rowId ?: if (rowFailed) null else insertOnce()
        if (id == null) {
            stop()
            return
        }
        val pending = mutableListOf<EntryEntity>()
        for (op in batch) {
            when (op) {
                is Op.Message -> runSuspendCatching { toEntry(id, op) }.getOrNull()?.let { pending += it }
                is Op.Write -> {
                    if (!insert(id, pending)) return stop()
                    pending.clear()
                    runSuspendCatching { op.block(id) }
                }
            }
        }
        if (!insert(id, pending)) return stop()
    }

    /** After the budget is given back, so a drop made while the last batch was written is counted. */
    private suspend fun writeDropped() {
        val id = rowId ?: return
        val droppedNow = synchronized(lock) { if (gone) return else dropped }
        if (droppedNow != droppedWritten) {
            // Best effort, and marked written either way: a write that keeps failing must not keep
            // the writer going round.
            runSuspendCatching { dao.updateDroppedMessages(id, droppedNow) }
            droppedWritten = droppedNow
        }
    }

    private suspend fun insertOnce(): Long? {
        val inserted = runSuspendCatching { insertRow() }.getOrNull()
        if (inserted == null) rowFailed = true else rowId = inserted
        insertedId.complete(inserted)
        return inserted
    }

    /** False when the row is gone, which ends the recorder; any other failure only loses [entries]. */
    private suspend fun insert(id: Long, entries: List<EntryEntity>): Boolean {
        if (entries.isEmpty()) return true
        if (runSuspendCatching { dao.insertEntries(entries) }.isSuccess) {
            onStored()
            return true
        }
        return runSuspendCatching { dao.exists(id) }.getOrDefault(true)
    }

    private fun stop() {
        synchronized(lock) {
            gone = true
            queue.clear()
            queuedBytes = 0
            queuedMessages = 0
        }
        insertedId.complete(null)
        stopped.complete(Unit)
    }

    private suspend fun toEntry(parent: Long, m: Op.Message): EntryEntity {
        if (m.subtype == "close") {
            return EntryEntity(
                parentId = parent,
                type = EntryType.MESSAGE,
                timestamp = m.timestamp,
                status = m.direction,
                subtype = m.subtype,
                size = 0L,
                closeCode = m.closeCode,
                closeReason = m.closeReason,
            )
        }
        val isText = m.text != null
        val captured = m.bytes ?: m.text!!.toByteArray(Charsets.UTF_8)
        // Before the body file is written, and guarded inside: nothing a labeler does can lose the
        // message or strand its file.
        val labelled = if (m.label == null) labelOf(m, captured) else null
        val whole = captured.size.toLong() == m.wireSize
        val hidden = if (isText) redactor?.body(captured, null) else null
        val bytes = hidden ?: captured
        val text = if (hidden != null) String(hidden, Charsets.UTF_8) else m.text
        // Redacting changes the length, and a size the payload falls short of means "cut".
        val size = if (hidden != null && whole) hidden.size.toLong() else m.wireSize
        val fitsPreview = bytes.size <= BodyStorage.BODY_PREVIEW_SIZE
        val preview = when {
            !isText -> "[binary, ${formatPayloadSize(m.wireSize)}]"
            fitsPreview -> text
            else -> String(bytes, 0, BodyStorage.BODY_PREVIEW_SIZE, Charsets.UTF_8)
        }
        // Small binary keeps its bytes in the row; anything past the preview gets a file.
        val ref = if (!fitsPreview) bodyStorage.write(bytes) else null
        val label = m.label ?: labelled?.label
        val name = m.name ?: labelled?.name
        if (graphQlWs?.matched == true && !markedGraphQl) {
            markedGraphQl = true
            runSuspendCatching { dao.setKindIfUnset(parent, TransactionKind.GRAPHQL_WS) }
        }
        return EntryEntity(
            parentId = parent,
            type = EntryType.MESSAGE,
            timestamp = m.timestamp,
            status = m.direction,
            subtype = m.subtype,
            label = label,
            name = name,
            preview = preview,
            bodyRef = ref,
            payload = if (!isText && fitsPreview) bytes else null,
            size = size,
            isText = isText,
            // Whole only if nothing was cut: not by the preview, not by the size cap.
            previewComplete = isText && fitsPreview && whole,
        )
    }

    /**
     * The first label the chain gives [m]: the host's labelers in order, then graphql-ws. Host code
     * runs here, on the writer, so every call is guarded — a labeler that throws is logged once and
     * dropped for this connection, and the message is stored as if it had said nothing.
     */
    private fun labelOf(m: Op.Message, bytes: ByteArray): MessageLabel? {
        val chain = labelChain ?: buildLabelChain().also { labelChain = it }
        if (chain.isEmpty()) return null
        val message = LabeledMessage(
            sent = m.direction == "sent",
            text = m.text,
            data = if (m.text == null) bytes else null,
            size = m.wireSize,
            isTruncated = bytes.size.toLong() < m.wireSize,
        )
        val each = chain.iterator()
        while (each.hasNext()) {
            val labeler = each.next()
            val result = runCatching { labeler.label(message) }
            result.exceptionOrNull()?.let { error ->
                // Removed before anything else runs: logging names the labeler by its class, never
                // its toString(), which is host code too and could throw past this guard.
                each.remove()
                Log.w(LOG_TAG, "Message labeler ${labeler.javaClass.name} threw; not used again on ${connection.url}", error)
            }
            // A label with nothing in it says nothing: the next labeler gets its turn.
            result.getOrNull()?.takeIf { it.label != null || it.name != null }?.let { return it }
        }
        return null
    }

    private fun buildLabelChain(): MutableList<ConnectionLabeler> {
        val chain = mutableListOf<ConnectionLabeler>()
        for (labeler in labelers) {
            runCatching { labeler.forConnection(connection) }
                .onFailure { Log.w(LOG_TAG, "Message labeler ${labeler.javaClass.name} threw; skipped on ${connection.url}", it) }
                .getOrNull()
                ?.let(chain::add)
        }
        graphQlWs?.let(chain::add)
        return chain
    }

    internal companion object {
        private const val LOG_TAG = "Netstat"
        const val STATUS_CLOSED = "closed"
        const val STATUS_FAILED = "failed"
        const val DEFAULT_MAX_QUEUED_BYTES = 8L * 1024 * 1024
        const val DEFAULT_MAX_QUEUED_MESSAGES = 10_000
        const val DEFAULT_BATCH_WINDOW_MS = 150L

        /** UTF-8 size without encoding: a caller's thread should not allocate a copy to measure. */
        fun utf8Length(s: String): Long {
            var n = 0L
            var i = 0
            while (i < s.length) {
                val c = s[i]
                n += when {
                    c.code < 0x80 -> 1
                    c.code < 0x800 -> 2
                    Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> {
                        i++
                        4
                    }
                    else -> 3
                }
                i++
            }
            return n
        }

        /** The longest start of [s] that is at most [maxBytes] in UTF-8, never splitting a character. */
        fun utf8Prefix(s: String, maxBytes: Long): String {
            var n = 0L
            var i = 0
            while (i < s.length) {
                val c = s[i]
                val pair = Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1])
                val size = when {
                    c.code < 0x80 -> 1
                    c.code < 0x800 -> 2
                    pair -> 4
                    else -> 3
                }
                if (n + size > maxBytes) break
                n += size
                i += if (pair) 2 else 1
            }
            return s.substring(0, i)
        }

        fun formatPayloadSize(bytes: Long): String = when {
            bytes < 1024 -> "${bytes} B"
            bytes < 1024 * 1024 -> "%.1f KB".format(Locale.ROOT, bytes / 1024.0)
            else -> "%.1f MB".format(Locale.ROOT, bytes / (1024.0 * 1024.0))
        }
    }
}
