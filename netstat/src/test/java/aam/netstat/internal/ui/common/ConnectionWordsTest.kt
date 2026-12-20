package aam.netstat.internal.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionWordsTest {

    @Test
    fun aWebSocketKeepsItsOwnWords() {
        val ws = ConnectionWords.of("websocket")
        assertTrue(ws.isWebSocket)
        assertEquals("WS", ws.badge)
        assertEquals("1 frame", ws.count(1))
        assertEquals("3 frames", ws.count(3))
        assertEquals("socket", ws.thing)
        assertEquals("socket", ws.scopePrefix)
        // Rows captured before the protocol column was projected read as sockets, as they were.
        assertTrue(ConnectionWords.of(null).isWebSocket)
    }

    @Test
    fun anyOtherProtocolGetsNeutralWordsAndAShortBadge() {
        val mqtt = ConnectionWords.of("mqtt")
        assertFalse(mqtt.isWebSocket)
        assertEquals("MQTT", mqtt.title)
        assertEquals("MQTT", mqtt.badge)
        assertEquals("connection", mqtt.thing)
        assertEquals("2 messages", mqtt.count(2))
        assertEquals("mqtt", mqtt.scopePrefix)
        assertEquals("SOCKET", ConnectionWords.of("socketio").badge)
    }
}
