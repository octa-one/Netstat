package aam.netstat.internal.ui.detail

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentSearchTest {

    private val options = BodySearchOptions()
    private val search = DocumentSearch(CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)
    private var runs = 0

    private fun ask(document: List<String>, query: String?) = search.search(document, query, options) { rangesIn ->
        runs++
        hitsByItem(document.size) { rangesIn(document[it]).size }
    }

    @Test
    fun everyOccurrenceIsAnEntry() {
        val lines = listOf("a a", "b", "a")
        ask(lines, "a")
        assertArrayEquals(intArrayOf(0, 0, 2), search.hitsFor(lines, "a", options)!!.items)
    }

    @Test
    fun aFoldedDocumentDoesNotGetTheHitsOfTheOldOne() {
        val open = listOf("x", "a")
        val folded = listOf("a")
        ask(open, "a")
        // Null, not empty: a count of zero would send the reader back to the first match.
        assertNull(search.hitsFor(folded, "a", options))
        ask(folded, "a")
        assertArrayEquals(intArrayOf(0), search.hitsFor(folded, "a", options)!!.items)
    }

    @Test
    fun aQueryStillBeingTypedHasNoHitsYet() {
        val lines = listOf("ab")
        ask(lines, "a")
        ask(lines, "ab")
        assertNull(search.hitsFor(lines, "ab", options))
        assertEquals(1, runs)
    }

    @Test
    fun aClearedQueryIsAnsweredAtOnce() {
        val lines = listOf("a")
        ask(lines, "a")
        ask(lines, null)
        assertEquals(0, search.hitsFor(lines, null, options)!!.items.size)
    }

    @Test
    fun theSameQuestionIsNotSearchedAgain() {
        val lines = listOf("a")
        ask(lines, "a")
        ask(lines, "a")
        assertEquals(1, runs)
        assertNotNull(search.hitsFor(lines, "a", options))
    }
}
