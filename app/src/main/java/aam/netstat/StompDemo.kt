package aam.netstat

import aam.netstat.api.ConnectionLabeler
import aam.netstat.api.LabeledConnection
import aam.netstat.api.LabeledMessage
import aam.netstat.api.MessageLabel
import aam.netstat.api.MessageLabeler
import aam.netstat.okhttp.NetstatOkHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Names STOMP frames for the inspector: the command is the label, the destination the name. A
 * MESSAGE only carries its subscription id, so the destination is remembered from the SUBSCRIBE.
 * Registered in [NetstatDemoApp]; frames that are not STOMP are left alone.
 */
internal object StompLabeler : MessageLabeler {
    private val COMMANDS = setOf(
        "CONNECT", "STOMP", "CONNECTED", "SEND", "SUBSCRIBE", "UNSUBSCRIBE", "ACK", "NACK",
        "BEGIN", "COMMIT", "ABORT", "DISCONNECT", "MESSAGE", "RECEIPT", "ERROR",
    )

    override fun forConnection(connection: LabeledConnection): ConnectionLabeler? =
        if (connection.protocol == "websocket") StompConnection() else null

    private class StompConnection : ConnectionLabeler {
        private val destinations = mutableMapOf<String, String>()

        override fun label(message: LabeledMessage): MessageLabel? {
            val text = message.text ?: return null
            val lines = text.substringBefore("\n\n").lines()
            val command = lines.first().trim().takeIf { it in COMMANDS } ?: return null
            val headers = lines.drop(1).mapNotNull { line ->
                line.indexOf(':').takeIf { it > 0 }?.let { line.substring(0, it) to line.substring(it + 1) }
            }.toMap()
            val id = headers["id"]
            val destination = headers["destination"]
            if (command == "SUBSCRIBE" && id != null && destination != null) destinations[id] = destination
            return MessageLabel(command, destination ?: headers["subscription"]?.let(destinations::get))
        }
    }
}

/** A STOMP frame: command, headers, a blank line, the body, and the NUL that ends every frame. */
private fun stompFrame(command: String, vararg headers: Pair<String, String>, body: String = ""): String =
    buildString {
        append(command).append('\n')
        headers.forEach { (name, value) -> append(name).append(':').append(value).append('\n') }
        append('\n').append(body).append(Char(0))
    }

/**
 * A STOMP session the way a third-party client opens one: it is handed a WebSocket.Factory and
 * never sees Netstat. The CONNECT goes out from inside onOpen, as real clients send it. The echo
 * server sends every frame back, so each appears sent and then received, both named.
 */
internal fun simulateStompSession(client: OkHttpClient) {
    val factory: WebSocket.Factory = NetstatOkHttp.webSocketFactory(client)
    val opened = CountDownLatch(1)
    val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(stompFrame("CONNECT", "accept-version" to "1.2", "host" to "echo.websocket.org"))
            opened.countDown()
        }
    }
    val socket = factory.newWebSocket(Request.Builder().url("wss://echo.websocket.org").build(), listener)
    if (!opened.await(10, TimeUnit.SECONDS)) {
        socket.cancel()
        return
    }
    socket.send(stompFrame("SUBSCRIBE", "id" to "sub-0", "destination" to "/topic/prices"))
    repeat(3) { n ->
        socket.send(stompFrame("SEND", "destination" to "/topic/prices", "content-type" to "application/json", body = """{"bid":0.8${4 + n}}"""))
    }
    Thread.sleep(2_000)
    socket.close(1000, "Done")
}
