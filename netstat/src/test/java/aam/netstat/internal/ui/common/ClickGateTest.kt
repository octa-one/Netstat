package aam.netstat.internal.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickGateTest {
    @Test
    fun aSecondTapIsIgnoredUntilTheWindowHasPassed() {
        val gate = ClickGate()
        assertTrue(gate.pass(1_000))
        assertFalse(gate.pass(1_001))
        assertFalse(gate.pass(1_000 + ClickGate.WINDOW_MS - 1))
        // Counted from the click that passed, not from the ones that were stopped.
        assertTrue(gate.pass(1_000 + ClickGate.WINDOW_MS))
    }
}
