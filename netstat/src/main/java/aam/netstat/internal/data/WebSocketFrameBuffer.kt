package aam.netstat.internal.data

import aam.netstat.internal.data.db.TransactionDao
import aam.netstat.internal.data.db.WebSocketFrameEntity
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
    private val buffer = mutableListOf<WebSocketFrameEntity>()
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

    fun enqueue(frame: WebSocketFrameEntity) {
        scope.launch {
            mutex.withLock {
                buffer.add(frame)
                if (buffer.size >= maxBufferSize) {
                    flushLocked()
                }
            }
        }
    }

    suspend fun flush() {
        mutex.withLock { flushLocked() }
    }

    private suspend fun flushLocked() {
        if (buffer.isEmpty()) return
        val batch = buffer.toList()
        buffer.clear()
        dao.insertWebSocketFrames(batch)
    }

    fun close() {
        running = false
        scope.launch { flush() }
    }
}
