package aam.netstat.internal.interceptor

import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

internal class NetstatWebSocket(
    private val delegate: WebSocket,
    private val listener: NetstatWebSocketListener,
) : WebSocket {

    override fun request(): Request = delegate.request()
    override fun queueSize(): Long = delegate.queueSize()

    override fun send(text: String): Boolean {
        listener.onSendText(text)
        return delegate.send(text)
    }

    override fun send(bytes: ByteString): Boolean {
        listener.onSendBytes(bytes)
        return delegate.send(bytes)
    }

    override fun close(code: Int, reason: String?): Boolean {
        listener.onSendClose(code, reason)
        return delegate.close(code, reason)
    }

    override fun cancel() {
        delegate.cancel()
    }
}
