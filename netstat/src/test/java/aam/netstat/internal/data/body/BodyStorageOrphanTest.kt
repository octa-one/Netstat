package aam.netstat.internal.data.body

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The two rules behind the body-file sweep. Deleting too little only wastes disk; deleting too much
 * destroys a capture the user is looking at, or one still being written — so both directions are
 * pinned here rather than left to the filesystem call that applies them.
 */
class BodyStorageOrphanTest {

    private val start = 1_000L

    private fun orphans(
        files: List<Pair<String, Long>>,
        referenced: Set<String> = emptySet(),
        writtenBefore: Long = start,
    ) = BodyStorage.orphansOf(files, referenced, writtenBefore)

    @Test
    fun `a file no row names is an orphan`() {
        val files = listOf("a.body" to 10L, "b.body" to 20L)
        assertEquals(listOf("a.body", "b.body"), orphans(files))
    }

    @Test
    fun `a referenced file is kept`() {
        val files = listOf("a.body" to 10L, "b.body" to 20L)
        assertEquals(listOf("b.body"), orphans(files, referenced = setOf("a.body")))
    }

    /**
     * The capture path writes the body first and inserts the row after. A file younger than the
     * sweep may simply be waiting for its row, so age — not just the absence of a ref — decides.
     */
    @Test
    fun `a file written since the sweep began is left alone`() {
        val files = listOf("old.body" to start - 1, "new.body" to start, "newer.body" to start + 1)
        assertEquals(listOf("old.body"), orphans(files))
    }

    @Test
    fun `a young file that is already referenced is kept for both reasons`() {
        val files = listOf("live.body" to start + 5)
        assertEquals(emptyList<String>(), orphans(files, referenced = setOf("live.body")))
    }

    @Test
    fun `an empty directory sweeps to nothing`() {
        assertEquals(emptyList<String>(), orphans(emptyList()))
    }

    /** Refs naming files that are already gone are not an error — the sweep reads the disk, not the DB. */
    @Test
    fun `refs with no file on disk are ignored`() {
        val files = listOf("a.body" to 10L)
        assertEquals(listOf("a.body"), orphans(files, referenced = setOf("vanished.body")))
    }
}
