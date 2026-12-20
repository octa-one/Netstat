package aam.netstat.okhttp.internal

import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.data.ConnectionRecorder
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.util.CertificateSerializer
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import okhttp3.CertificatePinner
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/**
 * Reports one OkHttp WebSocket to core's [ConnectionRecorder], which owns the order, the batching
 * and the row. What stays here is what only OkHttp knows: the handshake response with its TLS and
 * pinning details, and which callback means which state.
 *
 * Every report is queued in the order it is made, so a socket that dies right after the 101 can no
 * longer be left "open" by an open write committing after the failure, and a burst of frames lands
 * in the order it arrived.
 */
internal class NetstatWebSocketListener(
    private val repository: TransactionRepository,
    private val scope: CoroutineScope,
    private val delegate: WebSocketListener,
    private val tags: List<String>,
    private val certificatePinner: CertificatePinner? = null,
    /**
     * True when the app's sends go through a [NetstatWebSocket] ([aam.netstat.okhttp.NetstatOkHttp.newWebSocket]):
     * the callbacks then hand the app that same socket, so a frame it sends from inside one — a
     * STOMP CONNECT from onOpen, a reply from onMessage — is recorded like any other. A wrapped
     * listener alone has no recording socket to give, and passes OkHttp's own through.
     */
    private val recordsSends: Boolean = false,
) : WebSocketListener() {

    @Volatile
    private var recorder: ConnectionRecorder? = null

    @Volatile
    private var startedAt = 0L

    private var appSocket: NetstatWebSocket? = null

    /**
     * The one recording socket for [webSocket], made by whichever comes first: newWebSocket's
     * return, or a callback that beat it (OkHttp may call onOpen before newWebSocket returns). The
     * app sees one socket object either way.
     */
    @Synchronized
    fun adopt(webSocket: WebSocket): NetstatWebSocket =
        appSocket ?: NetstatWebSocket(webSocket, this).also { appSocket = it }

    private fun forApp(webSocket: WebSocket): WebSocket = if (recordsSends) adopt(webSocket) else webSocket

    /**
     * Opens the recorder — and with it the row, as "connecting". Called by
     * [aam.netstat.okhttp.NetstatOkHttp.newWebSocket] before the socket is created, so a connection
     * that never reaches 101 still has a row to fail on. Every callback calls it too and it runs at
     * most once: a wrapped listener does not see its request until the first callback.
     */
    @Synchronized
    fun onConnect(request: Request): ConnectionRecorder {
        recorder?.let { return it }
        startedAt = SystemClock.elapsedRealtime()
        return repository.openConnection(
            url = webSocketUrl(request.url),
            protocol = WEBSOCKET,
            requestHeaders = request.headers.toHeaderMap(),
            tags = tags,
            scope = scope,
        ).also { recorder = it }
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        // First, so startedAt is set before the handshake is timed against it.
        val recorder = onConnect(webSocket.request())
        val handshake = HandshakeCapture(response)
        recorder.write { id ->
            handshake.completeOn(id)
            repository.updateTransactionStatusIfLive(id, "open")
        }
        delegate.onOpen(forApp(webSocket), response)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        onConnect(webSocket.request()).received(text)
        delegate.onMessage(forApp(webSocket), text)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        onConnect(webSocket.request()).received(bytes.toByteArray())
        delegate.onMessage(forApp(webSocket), bytes)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        val recorder = onConnect(webSocket.request())
        recorder.closeFrame("received", code, reason)
        recorder.write { id -> repository.updateTransactionStatusIfLive(id, "closing") }
        delegate.onClosing(forApp(webSocket), code, reason)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        onConnect(webSocket.request()).closed()
        delegate.onClosed(forApp(webSocket), code, reason)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        // A socket that failed during the handshake never saw onOpen, so this may be the callback
        // that creates the row — the failure still has to land on it, with the refusal it got.
        val recorder = onConnect(webSocket.request())
        val handshake = response?.let { HandshakeCapture(it) }
        recorder.failed(
            errorType = t.javaClass.simpleName,
            errorMessage = t.message,
            before = handshake?.let { capture -> { id -> capture.completeOn(id) } },
        )
        delegate.onFailure(forApp(webSocket), t, response)
    }

    // Sent frames are reported by [NetstatWebSocket], which is only ever built after onConnect.
    fun onSendText(text: String) {
        recorder?.sent(text)
    }

    fun onSendBytes(bytes: ByteString) {
        recorder?.sent(bytes.toByteArray())
    }

    fun onSendClose(code: Int, reason: String?) {
        recorder?.closeFrame("sent", code, reason)
    }

    /** Handshake response read on the callback thread, applied once the row id is known. */
    private inner class HandshakeCapture(response: Response) {
        private val code = response.code
        private val headers = response.headers.toHeaderMap()
        // The upgrade as it went out — with the Upgrade, Connection and Sec-WebSocket-* headers
        // OkHttp adds, which the request the app built never had.
        private val requestHeaders = response.request.headers.toHeaderMap()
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
                requestHeaders = requestHeaders,
            )
        }
    }

    // Deliberately not Headers.toMultimap(), which lowercases header names.
    /** Headers as stored — with the configured redactions applied, like every HTTP capture. */
    private fun okhttp3.Headers.toHeaderMap(): Map<String, List<String>> {
        val redacted = NetstatRuntime.config().redactHeaders
        val map = mutableMapOf<String, List<String>>()
        for (name in names()) {
            map[name] = if (redacted.any { it.equals(name, ignoreCase = true) }) {
                listOf("**")
            } else {
                values(name)
            }
        }
        return map
    }

    /**
     * The socket's URL as the app wrote it. OkHttp rewrites ws:// and wss:// to http:// and
     * https:// on the way into a Request, so the scheme is mapped back.
     */
    private fun webSocketUrl(url: okhttp3.HttpUrl): String {
        val text = url.toString()
        return when (url.scheme) {
            "https" -> "wss" + text.removePrefix("https")
            "http" -> "ws" + text.removePrefix("http")
            else -> text
        }
    }

    private companion object {
        /** Core's `ConnectionProtocol.WEBSOCKET`, which is internal to it. */
        const val WEBSOCKET = "websocket"
    }
}
