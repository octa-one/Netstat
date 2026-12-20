package aam.netstat.internal.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WsCloseCodeTest {

    @Test
    fun ordinaryClosesAreNotFaults() {
        for (code in listOf(1000, 1001, 1005, 3000, 4000, 4999)) {
            assertFalse("$code", wsCloseIsAbnormal(code))
        }
        assertFalse("no code", wsCloseIsAbnormal(null))
    }

    @Test
    fun protocolAndServerFailuresAre() {
        for (code in listOf(1002, 1003, 1006, 1007, 1008, 1009, 1010, 1011, 1012, 1013, 1014, 1015)) {
            assertTrue("$code", wsCloseIsAbnormal(code))
        }
    }

    @Test
    fun aBlankReasonFallsBackToTheCodesMeaning() {
        // OkHttp reports a close without a reason as "", not null; it used to print "1000 · ".
        assertEquals("1000 · normal closure", wsCloseLabel(1000, ""))
        assertEquals("1000 · normal closure", wsCloseLabel(1000, "  "))
        assertEquals("1000 · normal closure", wsCloseLabel(1000, null))
        assertEquals("1000 · Done", wsCloseLabel(1000, "Done"))
        // An application code has no spec meaning: the bare code, never a trailing separator.
        assertEquals("4000", wsCloseLabel(4000, ""))
    }

    @Test
    fun anEndedConnectionReadsLikeEveryOtherDuration() {
        // Values with no decimal point: formatDuration's "2.1 s" follows the default locale.
        assertEquals("999 ms", formatConnAge(999, live = false))
        assertEquals("0s", formatConnAge(999, live = true))
        assertEquals("2m 41s", formatConnAge(161_000, live = false))
        assertEquals("2m 41s", formatConnAge(161_000, live = true))
    }
}
