package aam.netstat.internal.ui.detail.renderers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyViewsTest {

    private fun offered(contentType: String, body: String) =
        resolveBodyViews(contentType, body.toByteArray(), customRenderers = emptyList())

    @Test
    fun xmlSentAsPlainTextCanBeForced() {
        val views = offered("text/plain", "<a/>")
        assertEquals(listOf(RAW_LABEL, HEX_LABEL), views.map { it.label })
        assertTrue(otherBodyViews(views, inMemory = true).any { it.label == "XML" })
    }

    @Test
    fun aBodyThatOnlyClaimsToBeJsonIsShownRaw() {
        for (body in listOf("{\"a\":[1,", "{\"a\":1} and more", "[INFO] started")) {
            val views = offered("application/json", body)
            assertEquals(body, listOf(RAW_LABEL, HEX_LABEL), views.map { it.label })
            assertTrue("it can still be forced", otherBodyViews(views, inMemory = true).any { it.label == "JSON" })
        }
        assertEquals("one value per line", "JSON", offered("application/json", "{\"a\":1}\n{\"b\":2}\n").first().label)
        assertEquals("too large to be read here", "JSON", offered("application/json", "").first().label)
    }

    @Test
    fun aViewAlreadyOfferedIsNotOfferedTwice() {
        val others = otherBodyViews(offered("application/xml", "<a/>"), inMemory = true).map { it.label }
        assertEquals(listOf(GRAPHQL_LABEL, "JSON", "Image", "Form"), others)
    }

    @Test
    fun aBodyTooLargeForMemoryOffersOnlyWhatReadsTheFile() {
        val others = otherBodyViews(offered("text/plain", ""), inMemory = false)
        assertEquals(listOf("Image"), others.map { it.label })
    }
}
