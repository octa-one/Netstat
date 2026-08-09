package aam.netstat.internal.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The persisted status is the only thing that says whether a captured socket is still running, and
 * every clock on the WebSocket screens is driven off the answer. A state that reads as live when it
 * is not counts up forever — which is exactly what a socket abandoned by a killed process used to
 * do, before the startup sweep gave it a terminal status.
 */
class WsConnStateTest {

    @Test
    fun `persisted statuses map to their state`() {
        assertEquals(WsConnState.Connecting, wsConnState("connecting", hasCloseFrame = false))
        assertEquals(WsConnState.Connected, wsConnState("open", hasCloseFrame = false))
        assertEquals(WsConnState.Closed, wsConnState("closing", hasCloseFrame = false))
        assertEquals(WsConnState.Closed, wsConnState("closed", hasCloseFrame = false))
        assertEquals(WsConnState.Failed, wsConnState("failed", hasCloseFrame = false))
        assertEquals(WsConnState.Interrupted, wsConnState("interrupted", hasCloseFrame = false))
    }

    @Test
    fun `an interrupted socket is terminal, close frame or not`() {
        assertFalse(wsConnState("interrupted", hasCloseFrame = false).isLive)
        assertFalse(wsConnState("interrupted", hasCloseFrame = true).isLive)
    }

    @Test
    fun `only connecting and connected are live`() {
        val live = WsConnState.entries.filter { it.isLive }
        assertEquals(listOf(WsConnState.Connecting, WsConnState.Connected), live)
    }

    /** An unknown status still falls back to the close frame rather than assuming either way. */
    @Test
    fun `an unrecognised status reads from the frames`() {
        assertEquals(WsConnState.Closed, wsConnState("something-new", hasCloseFrame = true))
        assertEquals(WsConnState.Connected, wsConnState("something-new", hasCloseFrame = false))
        assertEquals(WsConnState.Connected, wsConnState(null, hasCloseFrame = false))
    }

    @Test
    fun `status matching ignores case`() {
        assertTrue(wsConnState("OPEN", hasCloseFrame = false).isLive)
        assertFalse(wsConnState("Interrupted", hasCloseFrame = false).isLive)
    }
}
