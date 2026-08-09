package aam.netstat.internal.data

import aam.netstat.internal.data.db.TransactionDao
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.data.db.toEntry
import aam.netstat.internal.protocol.GraphQlParser
import androidx.annotation.RestrictTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class WebSocketFrameBuffer internal constructor(
    private val dao: TransactionDao,
    private val scope: CoroutineScope,
    private val flushIntervalMs: Long = 500L,
    private val maxBufferSize: Int = 50,
) {
    private val mutex = Mutex()
    private val buffer = mutableListOf<WebSocketFrameRecord>()

    /**
     * Subscription id → operation name, learned from the `subscribe` frames of this connection.
     *
     * Only `subscribe` carries the name; every `next` / `error` / `complete` after it references
     * the id alone, so design 3k's "next · OrderUpdates" row is only possible with this. A frame
     * whose id was never announced (capture attached to a socket mid-subscription) keeps a null
     * name and falls back to the connection URL rather than borrowing another operation's.
     */
    private val operationNames = mutableMapOf<String, String>()

    /** Set once the first graphql-ws message is recognised, so the row is marked exactly once. */
    @Volatile
    private var markedGraphQl = false

    @Volatile
    private var running = true

    init {
        scope.launch {
            while (running) {
                delay(flushIntervalMs)
                flush()
            }
        }
    }

    fun enqueue(frame: WebSocketFrameRecord) {
        scope.launch {
            mutex.withLock {
                buffer.add(decorate(frame))
                if (buffer.size >= maxBufferSize) {
                    flushLocked()
                }
            }
        }
    }

    /**
     * Reads a text frame as a graphql-ws envelope and records what it says about itself.
     *
     * Only the two derived columns are written — the payload stays exactly as it came off the wire,
     * because this is an inspector and the envelope is part of what was captured. The list unwraps
     * it again for display (3k); the frame screen still shows the real frame.
     */
    private suspend fun decorate(frame: WebSocketFrameRecord): WebSocketFrameRecord {
        if (frame.opcode != "text") return frame
        val message = GraphQlParser.parseWsMessage(frame.payloadPreview) ?: return frame

        val name = message.operationName ?: message.id?.let { operationNames[it] }
        if (message.operationName != null && message.id != null) {
            operationNames[message.id] = message.operationName
        }
        if (!markedGraphQl) {
            markedGraphQl = true
            runCatching { dao.setKindIfUnset(frame.transactionId, TransactionKind.GRAPHQL_WS) }
        }
        return frame.copy(gqlType = message.type, gqlOperationName = name)
    }

    suspend fun flush() {
        mutex.withLock { flushLocked() }
    }

    private suspend fun flushLocked() {
        if (buffer.isEmpty()) return
        val batch = buffer.toList()
        buffer.clear()
        dao.insertEntries(batch.map { it.toEntry() })
    }

    fun close() {
        running = false
        scope.launch { flush() }
    }
}
