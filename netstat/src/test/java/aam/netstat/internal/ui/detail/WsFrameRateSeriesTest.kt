package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.RateTick
import org.junit.Assert.assertEquals
import org.junit.Test

class WsFrameRateSeriesTest {

    @Test
    fun `ticks past the window are left out and the peak is counted per second`() {
        val ticks = listOf(
            RateTick(tick = 5, count = 2), // 0.5 s
            RateTick(tick = 1000, count = 3), // 100.0 s
            RateTick(tick = 1005, count = 4), // 100.5 s: the same second as the one before
            RateTick(tick = 1800, count = 1), // 180.0 s: the window's last instant
            RateTick(tick = 1801, count = 99), // 180.1 s: past it
        )
        val series = wsFrameRateSeries(ticks, openedAt = 0, endAt = 180_000)

        assertEquals(30, series.bars.size)
        assertEquals(7, series.peakPerSecond)
        assertEquals(1f, series.bars[16]) // 100 s of 180, in 30 bars
        assertEquals(2f / 7, series.bars[0])
        assertEquals(1f / 7, series.bars[29])
    }

    @Test
    fun `a tick the window starts inside of still counts`() {
        // The window opens at 1.05 s, inside the tick [1.0 s, 1.1 s).
        val series = wsFrameRateSeries(listOf(RateTick(tick = 10, count = 2)), openedAt = 1_050, endAt = 2_000)
        assertEquals(1f, series.bars[0])
        assertEquals(2, series.peakPerSecond)
    }

    @Test
    fun `only the last window of a long connection is drawn`() {
        val series = wsFrameRateSeries(listOf(RateTick(tick = 0, count = 5)), openedAt = 0, endAt = 3_600_000)
        assertEquals(0, series.peakPerSecond)
        assertEquals(List(30) { 0f }, series.bars)
    }
}
