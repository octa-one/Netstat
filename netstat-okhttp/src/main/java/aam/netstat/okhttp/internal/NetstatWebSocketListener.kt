package aam.netstat.okhttp.internal

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.WebSocketFrameBuffer
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.util.CertificateSerializer
import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.CertificatePinner
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.atomic.AtomicBoolean

internal class NetstatWebSocketListener(
    private val repository: TransactionRepository,
    private val bodyStorage: BodyStorage,
    private val scope: CoroutineScope,
    private val delegate: WebSocketListener,
    private val tags: List<String>,
    private val certificatePinner: CertificatePinner? = null,
) : WebSocketListener() {

    private val transactionIdDeferred = CompletableDeferred<Long>()
    private val started = AtomicBoolean(false)

    /** Tail of the lifecycle write chain — see [launchLifecycle]. Guarded by [lifecycleLock]. */
    private val lifecycleLock = Any()
    private var lifecycleTail: Job? = null

    @Volatile
    private var frameBuffer: WebSocketFrameBuffer? = null

    @Volatile
    private var startedAt = 0L

    /**
     * Runs [block] after every lifecycle write launched before it, so the row's status moves in
     * callback order.
     *
     * OkHttp delivers onOpen/onClosing/onClosed/onFailure serially, but [scope] is backed by a
     * multi-threaded dispatcher with no ordering between launches: a socket that dies right after
     * the 101 runs onOpen's "open" write concurrently with onFailure's terminal write, and if
     * "open" commits second the row is left ticking as a live connection with a close time and an
     * error on it. Chaining each write onto the previous one's [Job] makes submission order the
     * commit order regardless of which thread picks the coroutine up.
     */
    private fun launchLifecycle(block: suspend () -> Unit) {
        synchronized(lifecycleLock) {
            val previous = lifecycleTail
            lifecycleTail = scope.launch {
                // join() never rethrows, so one failed write cannot strand the rest of the chain.
                previous?.join()
                // Don't crash the app for logging failures.
                runCatching { block() }
            }
        }
    }

    /**
     * Inserts the row for a handshake in flight (status "connecting").
     *
     * Called by [aam.netstat.okhttp.NetstatOkHttp.newWebSocket] before the socket is created, so a
     * connection that never reaches 101 still has a row to fail on. Every callback calls it too and
     * it runs at most once: a wrapped listener does not see its request until the first callback.
     */
    fun onConnect(request: Request) {
        if (!started.compareAndSet(false, true)) return
        startedAt = SystemClock.elapsedRealtime()
        val url = request.url.toString()
        val requestHeaders = request.headers.toHeaderMap()
        launchLifecycle {
            try {
                val id = repository.saveWebSocketConnecting(url, requestHeaders, tags)
                frameBuffer = repository.newWebSocketFrameBuffer(scope)
                transactionIdDeferred.complete(id)
            } catch (e: Exception) {
                // Frames and lifecycle updates awaiting the id bail out instead of hanging.
                transactionIdDeferred.completeExceptionally(e)
            }
        }
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        onConnect(webSocket.request())
        val handshake = HandshakeCapture(response)
        launchLifecycle {
            val id = awaitTransactionId() ?: return@launchLifecycle
            handshake.completeOn(id)
            repository.updateTransactionStatusIfLive(id, "open")
        }
        delegate.onOpen(webSocket, response)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        enqueueFrame("received", "text", text.toByteArray(Charsets.UTF_8))
        delegate.onMessage(webSocket, text)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        enqueueFrame("received", "binary", bytes.toByteArray())
        delegate.onMessage(webSocket, bytes)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        onConnect(webSocket.request())
        enqueueCloseFrame("received", code, reason)
        launchLifecycle {
            val id = awaitTransactionId() ?: return@launchLifecycle
            repository.updateTransactionStatusIfLive(id, "closing")
        }
        delegate.onClosing(webSocket, code, reason)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        onConnect(webSocket.request())
        val closedAt = System.currentTimeMillis()
        launchLifecycle {
            val id = awaitTransactionId()
            frameBuffer?.close()
            if (id != null) repository.closeTransaction(id, "closed", closedAt)
        }
        delegate.onClosed(webSocket, code, reason)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        // A socket that failed during the handshake never saw onOpen, so this may be the callback
        // that creates the row — the failure still has to land on it.
        onConnect(webSocket.request())
        val closedAt = System.currentTimeMillis()
        val errorType = t.javaClass.simpleName
        val errorMessage = t.message
        val handshake = response?.let { HandshakeCapture(it) }
        launchLifecycle {
            val id = awaitTransactionId()
            frameBuffer?.close()
            if (id == null) return@launchLifecycle
            handshake?.completeOn(id)
            repository.closeTransaction(id, "failed", closedAt)
            repository.updateTransactionError(id, errorType, errorMessage)
        }
        delegate.onFailure(webSocket, t, response)
    }

    fun onSendText(text: String) {
        enqueueFrame("sent", "text", text.toByteArray(Charsets.UTF_8))
    }

    fun onSendBytes(bytes: ByteString) {
        enqueueFrame("sent", "binary", bytes.toByteArray())
    }

    fun onSendClose(code: Int, reason: String?) {
        enqueueCloseFrame("sent", code, reason ?: "")
    }

    /** Awaits the row insert; null once it failed, so no caller blocks on a row that never lands. */
    private suspend fun awaitTransactionId(): Long? =
        runCatching { transactionIdDeferred.await() }.getOrNull()

    /** Handshake response read on the callback thread, applied once the row id is known. */
    private inner class HandshakeCapture(response: Response) {
        private val code = response.code
        private val headers = response.headers.toHeaderMap()
        private val durationMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
        private val httpProtocol = response.protocol.toString()
        private val handshake = response.handshake
        private val tlsVersion = handshake?.tlsVersion?.javaName
        private val cipherSuite = handshake?.cipherSuite?.javaName
        private val certificateChain = runCatching {
            handshake?.peerCertificates?.let { CertificateSerializer.serialize(it) }
        }.getOrNull()
        private val pinning: PinningCapture? = PinningCapturer.capture(
            certificatePinner,
            response.request.url.host,
            handshake?.peerCertificates,
        )

        suspend fun completeOn(transactionId: Long) {
            repository.completeWebSocketHandshake(
                transactionId, code, headers, durationMs, tlsVersion, cipherSuite, httpProtocol,
                certificateChain = certificateChain, pinning = pinning,
            )
        }
    }

    private fun enqueueFrame(direction: String, opcode: String, payload: ByteArray) {
        // Timestamped here, not in the coroutine: frames are ordered by timestamp, and the first
        // ones may wait on the row insert while later ones do not.
        val timestamp = System.currentTimeMillis()
        scope.launch {
            val id = awaitTransactionId() ?: return@launch
            val preview = if (opcode == "text" && payload.size <= BodyStorage.BODY_PREVIEW_SIZE) {
                String(payload, Charsets.UTF_8)
            } else if (opcode == "text") {
                String(payload, 0, BodyStorage.BODY_PREVIEW_SIZE, Charsets.UTF_8)
            } else {
                "[binary, ${formatPayloadSize(payload.size.toLong())}]"
            }
            val ref = if (payload.size > BodyStorage.BODY_PREVIEW_SIZE) {
                bodyStorage.write(payload)
            } else null

            frameBuffer?.enqueue(
                WebSocketFrameRecord(
                    transactionId = id,
                    timestamp = timestamp,
                    direction = direction,
                    opcode = opcode,
                    payloadRef = ref,
                    payloadPreview = preview,
                    payloadSize = payload.size.toLong(),
                    closeCode = null,
                    closeReason = null,
                )
            )
        }
    }

    private fun enqueueCloseFrame(direction: String, code: Int, reason: String) {
        val timestamp = System.currentTimeMillis()
        scope.launch {
            val id = awaitTransactionId() ?: return@launch
            frameBuffer?.enqueue(
                WebSocketFrameRecord(
                    transactionId = id,
                    timestamp = timestamp,
                    direction = direction,
                    opcode = "close",
                    payloadRef = null,
                    payloadPreview = null,
                    payloadSize = 0,
                    closeCode = code,
                    closeReason = reason,
                )
            )
        }
    }

    // Deliberately not Headers.toMultimap(), which lowercases header names.
    private fun okhttp3.Headers.toHeaderMap(): Map<String, List<String>> {
        val map = mutableMapOf<String, List<String>>()
        for (name in names()) {
            map[name] = values(name)
        }
        return map
    }

    private fun formatPayloadSize(bytes: Long): String = when {
        bytes < 1024 -> "${bytes}B"
        bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
        else -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
    }
}
