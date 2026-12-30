package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.detail.json.JsonNode
import aam.netstat.internal.ui.detail.json.flattenJson
import aam.netstat.internal.ui.detail.json.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonNodeTest {

    /** The lines of the tree, or null when the body is shown as text. */
    private fun tree(text: String, collapsed: Set<Int> = emptySet()): List<String>? =
        runCatching { JsonNode.parseAll(text.toByteArray()) }.getOrNull()
            ?.let { nodes -> flattenJson(nodes, collapsed).map { it.plainText() } }

    @Test
    fun `values one after another are each shown, as they were sent`() {
        assertEquals(listOf("{", "\"a\": 1", "}"), tree("\n {\"a\":1} \n"))
        assertEquals(listOf("{", "\"a\": 1", "}", "[", "2", "]"), tree("{\"a\":1}\n[2]\n"))
        assertEquals("each folds on its own", listOf("{ … 1 more items }", "[", "2", "]"), tree("{\"a\":1}\n[2]\n", setOf(0)))
    }

    @Test
    fun `what is not JSON to its end is shown as text`() {
        assertNull(tree("""{"a":1} and more"""))
        assertNull(tree("plain words"))
        assertNull("the last line was cut", tree("{\"a\":1}\n{\"b\":"))
        assertNull(tree(""))
    }
}
