package aam.netstat.internal.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BodyPreviewTest {

    private val png = String(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), Charsets.UTF_8)

    @Test
    fun aBinaryBodyIsNotShownAsText() {
        assertEquals(BINARY_PREVIEW, bodyPreviewLine(png))
    }

    @Test
    fun noBodyHasNoLine() {
        assertNull(bodyPreviewLine(null))
        assertNull(bodyPreviewLine(""))
    }

    @Test
    fun textStaysAsItIs() {
        val json = "{\n\t\"name\": \"Zoë\"\r\n}"
        assertEquals(json, bodyPreviewLine(json))
    }

    @Test
    fun aCharacterCutAtTheEndOfALongPreviewDoesNotHideIt() {
        val cut = "a".repeat(8000) + Char(0xFFFD)
        assertEquals(cut, bodyPreviewLine(cut))
    }
}
