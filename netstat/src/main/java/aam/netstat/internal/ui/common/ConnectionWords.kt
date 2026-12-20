package aam.netstat.internal.ui.common

import aam.netstat.internal.data.db.ConnectionProtocol

/**
 * How the screens name a connection and its messages. A WebSocket keeps the words its screens were
 * designed with — "socket", "frames", the 101 handshake — and any other protocol a host reports
 * through `Netstat.openConnection` gets neutral ones: an MQTT session is a "connection" whose
 * "messages" were never frames, and has no upgrade to describe.
 *
 * Pure, so the list (which has no composition when it builds a row's look) and the screens agree.
 */
internal class ConnectionWords private constructor(
    val isWebSocket: Boolean,
    /** The screen title: "WebSocket", "MQTT". */
    val title: String,
    /** The list badge: "WS", "MQTT" — short, it sits in a fixed-width slot. */
    val badge: String,
    /** What the connection is called in a sentence: "socket", "connection". */
    val thing: String,
    /** One message / several: "frame" / "frames", "message" / "messages". */
    val message: String,
    val messages: String,
    /** The prefix of the list's scope chip: `socket:orders`, `mqtt:broker.example.com`. */
    val scopePrefix: String,
) {
    fun count(n: Int): String = if (n == 1) "1 $message" else "$n $messages"

    internal companion object {
        private val WEBSOCKET = ConnectionWords(
            isWebSocket = true, title = "WebSocket", badge = "WS", thing = "socket",
            message = "frame", messages = "frames", scopePrefix = "socket",
        )

        fun of(protocol: String?): ConnectionWords {
            if (protocol == null || protocol == ConnectionProtocol.WEBSOCKET) return WEBSOCKET
            val name = protocol.uppercase()
            return ConnectionWords(
                isWebSocket = false,
                title = name,
                badge = name.take(MAX_BADGE),
                thing = "connection",
                message = "message",
                messages = "messages",
                scopePrefix = protocol,
            )
        }

        /** Wider than a method badge ("DELETE" is 6) would crowd the title; a longer id is cut. */
        private const val MAX_BADGE = 6
    }
}
