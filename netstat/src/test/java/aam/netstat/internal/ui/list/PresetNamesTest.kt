package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A name identifies one preset. Saving under a taken one is refused, and the only clash the user
 * cannot prevent — a build shipping a built-in called what they already called something — resolves
 * in their favour.
 */
class PresetNamesTest {

    @Test
    fun `a name is taken regardless of case or surrounding space`() {
        val taken = setOf("Checkout debugging", "Slow calls")
        assertTrue(taken.reserves("Checkout debugging"))
        assertTrue(taken.reserves("checkout DEBUGGING"))
        assertTrue(taken.reserves("  Slow calls  "))
        assertFalse(taken.reserves("Checkout"))
        assertFalse(taken.reserves("Slow calls 2"))
    }

    @Test
    fun `nothing is taken in an empty list`() {
        assertFalse(emptySet<String>().reserves("Anything"))
    }

    @Test
    fun `a built-in whose name a saved preset holds is dropped`() {
        val saved = listOf("Failures" to FilterState(statusBuckets = ERROR_BUCKETS))
        val configured = listOf(
            "failures" to FilterState(statusBuckets = setOf("5xx")),
            "Slow calls" to FilterState(minDuration = 1000),
        )
        // The saved one wins: the user made it, and those are the filters they expect by that name.
        assertEquals(listOf("Slow calls"), configured.notNamedIn(saved).map { it.first })
    }

    @Test
    fun `built-ins survive when nothing shadows them`() {
        val configured = listOf("Failures" to FilterState(statusBuckets = ERROR_BUCKETS))
        assertEquals(configured, configured.notNamedIn(emptyList()))
    }
}
