package aam.netstat.internal.ui.common

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Numbers read the same whatever language the phone is in: exports and bug reports are shared. */
class HttpFormatTest {

    private val original = Locale.getDefault()

    // Its own digits, and a comma for the decimal point.
    @Before
    fun setUp() = Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))

    @After
    fun tearDown() = Locale.setDefault(original)

    @Test
    fun aLocaleWithItsOwnDigitsChangesNothing() {
        assertEquals("1.2 s", formatDuration(1_240))
        assertEquals("6m 02s", formatDuration(362_000))
        assertEquals("24.0 KB", formatSize(24_600))
        assertEquals("1.0 MB", formatSize(1_048_576))
    }
}
