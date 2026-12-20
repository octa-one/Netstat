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
