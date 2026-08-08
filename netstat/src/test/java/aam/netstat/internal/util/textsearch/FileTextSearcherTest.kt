package aam.netstat.internal.util.textsearch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class FileTextSearcherTest {

    private fun tempFile(bytes: ByteArray): File =
        File.createTempFile("netstat-search", ".txt").apply {
            deleteOnExit()
            writeBytes(bytes)
        }

    private fun tempFile(text: String): File = tempFile(text.toByteArray(Charsets.UTF_8))

    private fun offsets(file: File, mode: SourceMode, needle: String, ignoreCase: Boolean = false): List<Long> =
        runBlocking {
            FileTextSearcher(file, mode).use { it.search(needle, ignoreCase).toList() }
        }

    /** Runs [needle] through both providers and asserts they agree; returns the shared result. */
    private fun offsetsBothProviders(file: File, needle: String, ignoreCase: Boolean = false): List<Long> {
        val heap = offsets(file, SourceMode.HEAP, needle, ignoreCase)
        val mmap = offsets(file, SourceMode.MMAP, needle, ignoreCase)
        assertEquals("HEAP and MMAP must produce identical offsets", heap, mmap)
        return heap
    }

    // --- Basic matches ---

    @Test
    fun match_at_offset_zero_and_eof() {
        val file = tempFile("needle in the middle needle")
        assertEquals(listOf(0L, 21L), offsetsBothProviders(file, "needle"))
    }

    @Test
    fun no_match_yields_empty() {
        val file = tempFile("the quick brown fox")
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, "zebra"))
    }

    @Test
    fun overlapping_matches_all_reported() {
        // "aa" in "aaaaa" -> overlaps are reported: offsets 0,1,2,3.
        val file = tempFile("aaaaa")
        assertEquals(listOf(0L, 1L, 2L, 3L), offsetsBothProviders(file, "aa"))
    }

    // --- Chunk boundary (forces a file larger than STEP) ---

    @Test
    fun match_straddling_chunk_boundary_found_once() {
        val step = ChunkSource.STEP
        val needle = "boundary"
        val nb = needle.toByteArray()
        val total = step + 500
        val data = ByteArray(total) { '.'.code.toByte() }
        val atZero = 0
        val straddle = step - 4          // spans the seam at `step`
        val atEof = total - nb.size
        System.arraycopy(nb, 0, data, atZero, nb.size)
        System.arraycopy(nb, 0, data, straddle, nb.size)
        System.arraycopy(nb, 0, data, atEof, nb.size)
        val file = tempFile(data)

        // Straddling match must appear exactly once (no duplicate across the overlap region).
        assertEquals(
            listOf(atZero.toLong(), straddle.toLong(), atEof.toLong()),
            offsetsBothProviders(file, needle),
        )
    }

    // --- Case folding ---

    @Test
    fun case_insensitive_ascii() {
        val file = tempFile("Hello HELLO hello")
        assertEquals(listOf(0L, 6L, 12L), offsetsBothProviders(file, "hello", ignoreCase = true))
        assertEquals(listOf(12L), offsetsBothProviders(file, "hello", ignoreCase = false))
    }

    @Test
    fun case_insensitive_cyrillic_both_lead_byte_ranges() {
        // "Привет" mixes П (D0 lead) and р (flips to D1). Match upper haystack with lower needle.
        val file = tempFile("ПРИВЕТ и привет")
        val result = offsetsBothProviders(file, "привет", ignoreCase = true)
        assertEquals(2, result.size)
        assertEquals(0L, result[0]) // "ПРИВЕТ" at byte 0
    }

    @Test
    fun case_insensitive_yo() {
        val file = tempFile("Ёлка ёлка")
        val result = offsetsBothProviders(file, "ёлка", ignoreCase = true)
        assertEquals(2, result.size)
    }

    @Test
    fun multibyte_no_false_positive() {
        // ASCII bytes (0x00–0x7F) can never appear as a continuation byte of a multibyte char,
        // so an ASCII needle never false-matches inside Cyrillic text.
        val file = tempFile("Привет мир")
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, "p")) // Latin p (0x70)
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, "P"))
    }

    // --- Degenerate inputs ---

    @Test
    fun empty_needle_yields_empty() {
        val file = tempFile("something")
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, ""))
    }

    @Test
    fun needle_longer_than_file_yields_empty() {
        val file = tempFile("abc")
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, "abcdefgh"))
    }

    @Test
    fun empty_file_yields_empty() {
        val file = tempFile(ByteArray(0))
        assertEquals(emptyList<Long>(), offsetsBothProviders(file, "x"))
    }

    // --- Line index ---

    @Test
    fun line_index_lf_and_crlf() {
        val file = tempFile("first\nsecond\r\nthird")
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            assertEquals(3, s.lineCount())
            assertEquals("first", s.lineText(1))
            assertEquals("second", s.lineText(2))   // trailing \r\n stripped
            assertEquals("third", s.lineText(3))

            assertEquals(1, s.lineNumberAt(0))
            assertEquals(1, s.lineNumberAt(4))       // still in "first"
            assertEquals(2, s.lineNumberAt(6))       // start of "second"
            assertEquals(3, s.lineNumberAt(15))      // in "third"
        }
    }

    @Test
    fun line_number_of_match_offset() {
        val text = "alpha\nbeta gamma\ndelta"
        val file = tempFile(text)
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            val at = offsets(file, SourceMode.HEAP, "gamma").single()
            assertEquals(2, s.lineNumberAt(at))
        }
    }

    @Test
    fun column_at_ascii() {
        val file = tempFile("abc\ndef")
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            assertEquals(0, s.columnAt(0)) // 'a', col 0 of line 1
            assertEquals(2, s.columnAt(2)) // 'c', col 2 of line 1
            assertEquals(0, s.columnAt(4)) // 'd', col 0 of line 2
            assertEquals(1, s.columnAt(5)) // 'e', col 1 of line 2
        }
    }

    @Test
    fun column_at_multibyte_is_char_not_byte() {
        // "Zя9": Z=1 byte, я=2 bytes (D1 8F), 9=1 byte. '9' is byte offset 3 but char column 2.
        val file = tempFile("Zя9")
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            val at9 = offsets(file, SourceMode.HEAP, "9").single()
            assertEquals(3L, at9)          // byte offset
            assertEquals(2, s.columnAt(at9)) // char column (Z + я = 2 chars before it)
        }
    }

    @Test
    fun empty_file_has_single_empty_line() {
        val file = tempFile(ByteArray(0))
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            assertEquals(1, s.lineCount())
            assertEquals("", s.lineText(1))
        }
    }

    // --- Cancellation ---

    @Test
    fun collected_flow_stops_when_scope_cancelled() = runBlocking {
        // 4 MB of 'a'; "a" matches every byte -> a long-running scan to cancel mid-flight.
        val file = tempFile(ByteArray(4 shl 20) { 'a'.code.toByte() })
        FileTextSearcher(file, SourceMode.HEAP).use { s ->
            val seen = AtomicInteger()
            val started = CompletableDeferred<Unit>()
            val job = launch(Dispatchers.Default) {
                s.search("a", ignoreCase = false).collect {
                    if (seen.incrementAndGet() == 5) started.complete(Unit)
                }
            }
            started.await()
            job.cancelAndJoin()
            val countAtCancel = seen.get()
            delay(50)
            assertTrue(job.isCancelled)
            assertEquals("no emissions after cancellation", countAtCancel, seen.get())
            // and it stopped well before scanning the whole 4M-match file
            assertTrue(countAtCancel < (4 shl 20))
        }
    }
}
