package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficSlicesTest {

    @Test
    fun arrivalsLandInTheNewestSliceAndMoveLeft() {
        val slices = TrafficSlices().plus(2).plus(1).next().plus(4)
        assertEquals(listOf(0, 0, 0, 3, 4), slices.counts)
    }

    @Test
    fun itGoesQuietOnceEverySliceHasPassed() {
        var slices = TrafficSlices().plus(1)
        repeat(4) { slices = slices.next() }
        assertFalse(slices.isQuiet)
        assertTrue(slices.next().isQuiet)
    }

    @Test
    fun oneEntryIsVisibleAndAFloodStaysInBounds() {
        assertEquals(0f, TrafficSlices().levels().last(), 0f)
        assertTrue(TrafficSlices().plus(1).levels().last() > 0.15f)
        assertEquals(1f, TrafficSlices().plus(5_000).levels().last(), 0f)
    }

    @Test
    fun arrivalsAreTheStepsInTheNewestId() {
        val counter = ArrivalCounter()
        assertEquals(listOf(0, 1, 0, 4), listOf(100L, 101L, 101L, 105L).map(counter::arrived))
    }

    @Test
    fun aRequestAfterClearingIsOneArrival() {
        val counter = ArrivalCounter()
        assertEquals(listOf(0, 0, 1), listOf(2_000L, 0L, 2_001L).map(counter::arrived))
    }

    @Test
    fun aRequestIntoACaptureClearedEarlierIsOneArrival() {
        val counter = ArrivalCounter()
        assertEquals(listOf(0, 1, 2), listOf(0L, 2_001L, 2_003L).map(counter::arrived))
    }
}
