package aam.netstat.internal.interceptor

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.WebSocketFrameBuffer
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.WebSocketFrameEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

internal class NetstatWebSocketListener @AssistedInject constructor(
    private val repository: TransactionRepository,
    private val bodyStorage: BodyStorage,
    private val scope: CoroutineScope,
    @Assisted private val delegate: WebSocketListener,
    @Assisted private val tags: List<String>,
) : WebSocketListener() {

    @AssistedFactory
    internal interface Factory {
        fun create(delegate: WebSocketListener, tags: List<String>): NetstatWebSocketListener
    }

    private val transactionIdDeferred = CompletableDeferred<Long>()
    private var frameBuffer: WebSocketFrameBuffer? = null

    override fun onOpen(webSocket: WebSocket, response: Response) {
        scope.launch {
            try {
                val id = repository.saveWebSocketTransaction(
                    url = webSocket.request().url.toString(),
                    requestHeaders = webSocket.request().headers,
                    responseCode = response.code,
                    responseHeaders = response.headers,
                    tags = tags,
                )
                repository.updateTransactionStatus(id, "open")
                frameBuffer = WebSocketFrameBuffer(repository.dao, scope)
                transactionIdDeferred.complete(id)
            } catch (e: Exception) {
                transactionIdDeferred.completeExceptionally(e)
            }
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
        scope.launch {
            val id = transactionIdDeferred.await()
            repository.updateTransactionStatus(id, "closing")
        }
        enqueueCloseFrame("received", code, reason)
        delegate.onClosing(webSocket, code, reason)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        scope.launch {
            frameBuffer?.close()
            val id = transactionIdDeferred.await()
            repository.updateTransactionStatus(id, "closed")
        }
        delegate.onClosed(webSocket, code, reason)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        scope.launch {
            frameBuffer?.close()
            if (transactionIdDeferred.isCompleted) {
                val id = transactionIdDeferred.await()
                repository.updateTransactionStatus(id, "failed")
                repository.updateTransactionError(id, t.javaClass.simpleName, t.message)
            }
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

    private fun enqueueFrame(direction: String, opcode: String, payload: ByteArray) {
        scope.launch {
            val id = try { transactionIdDeferred.await() } catch (_: Exception) { return@launch }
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
                WebSocketFrameEntity(
                    transactionId = id,
                    timestamp = System.currentTimeMillis(),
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
        scope.launch {
            val id = try { transactionIdDeferred.await() } catch (_: Exception) { return@launch }
            frameBuffer?.enqueue(
                WebSocketFrameEntity(
                    transactionId = id,
                    timestamp = System.currentTimeMillis(),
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

    private fun formatPayloadSize(bytes: Long): String = when {
        bytes < 1024 -> "${bytes}B"
        bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
        else -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
    }
}
