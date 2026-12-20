package aam.netstat.internal.ui.list

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactCountTest {

    @Test
    fun largeCountsAreShortenedAndNeverRoundedUp() {
        val expected = mapOf(
            0 to "0", 999 to "999", 1_000 to "1k", 1_099 to "1k", 2_849 to "2.8k", 9_999 to "9.9k",
            10_500 to "10k", 999_999 to "999k", 1_000_000 to "1M", 1_250_000 to "1.2M", Int.MAX_VALUE to "2147M",
        )
        expected.forEach { (count, text) -> assertEquals(text, compactCount(count)) }
    }

    @Test
    fun theHeaderHasAShortWordForEveryCountItShows() {
        val stat = requestStat(53, 11, 2_849)
        assertEquals("2.8k messages", stat.trailing)
        assertEquals("2.8k msg", stat.trailingShort)
        assertEquals("req" to "err", shortNoun(stat.noun) to shortNoun(stat.secondaryNoun!!))
        assertEquals("events", shortNoun("events"))
    }
}
