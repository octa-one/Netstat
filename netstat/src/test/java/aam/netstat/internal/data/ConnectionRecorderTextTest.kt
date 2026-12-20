package aam.netstat.internal.data

import aam.netstat.internal.data.ConnectionRecorder.Companion.utf8Length
import aam.netstat.internal.data.ConnectionRecorder.Companion.utf8Prefix
import org.junit.Assert.assertEquals
import org.junit.Test

/** The caller-thread text measuring: no encoding, and a cut never splits a character. */
class ConnectionRecorderTextTest {

    private val samples = listOf("", "plain", "привет", "日本語", "a😀b", "😀😀", "x".repeat(1000))

    @Test
    fun lengthMatchesTheEncoder() {
        for (s in samples) assertEquals(s, s.toByteArray(Charsets.UTF_8).size.toLong(), utf8Length(s))
    }

    @Test
    fun aPrefixFitsTheBudgetAndEndsOnACharacter() {
        for (s in samples) {
            for (budget in 0L..12L) {
                val prefix = utf8Prefix(s, budget)
                assertEquals(true, s.startsWith(prefix))
                assertEquals(true, utf8Length(prefix) <= budget)
                // Not a lone surrogate at the end.
                assertEquals(false, prefix.isNotEmpty() && Character.isHighSurrogate(prefix.last()))
                // The longest such prefix: one more character would not fit.
                if (prefix.length < s.length) {
                    val next = if (Character.isHighSurrogate(s[prefix.length])) 2 else 1
                    assertEquals(true, utf8Length(s.substring(0, prefix.length + next)) > budget)
                }
            }
        }
        assertEquals("a", utf8Prefix("a😀b", 4))
        assertEquals("a😀", utf8Prefix("a😀b", 5))
    }
}
