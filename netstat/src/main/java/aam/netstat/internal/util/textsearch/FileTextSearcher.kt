package aam.netstat.internal.util.textsearch

import androidx.collection.LongList
import androidx.collection.MutableLongList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okio.buffer
import okio.source
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/**
 * Search-as-you-type over a single local text file, from a few KB up to ~50 MB.
 *
 * ## Offset space
 * Every offset in this API is a **byte offset into the UTF-8 file** — never a UTF-16 string index.
 * There is exactly one offset space; matching, the line index, and [lineNumberAt] all speak it.
 * UTF-8 is self-synchronizing, so a byte-level match is always codepoint-aligned; we never decode
 * the haystack to match, only the small windows needed for display ([lineText]).
 *
 * ## One algorithm, every size
 * The matching code is identical regardless of file size — no `String.contains` fast path, no
 * size-based fork in the match semantics. The only size fork is which buffer provider feeds bytes
 * to the scanner (see [ChunkSource]); it changes nothing the scanner sees.
 *
 * @see search
 */
internal class FileTextSearcher internal constructor(
    private val file: File,
    mode: SourceMode,
) : Closeable {

    constructor(file: File) : this(file, ChunkSource.defaultMode(file.length()))

    private val source: ChunkSource = ChunkSource.open(file, mode)
    private val fileSize: Long = file.length()

    @Volatile
    private var lineStarts: LongList? = null

    /**
     * Emits the byte offset of every match of [needle], incrementally as the scan finds them.
     *
     * The scan is single-threaded on [Dispatchers.Default]; collect it with `flatMapLatest` so a
     * new keystroke cancels the in-flight scan. Overlapping matches are all reported (`"aa"` in
     * `"aaa"` yields offsets 0 and 1). A needle that encodes to zero bytes yields an empty flow.
     *
     * @param ignoreCase case-insensitive match. **ASCII and Cyrillic only** — folding is
     *   length-preserving so offsets stay valid. No Unicode normalization, no locale-sensitive
     *   casing (Turkish dotless `ı` is explicitly out of scope). See [CaseFold].
     */
    fun search(needle: String, ignoreCase: Boolean): Flow<Long> {
        val needleBytes = needle.toByteArray(Charsets.UTF_8)
        if (needleBytes.isEmpty()) return emptyFlow()

        // Fold the needle once; the haystack is folded on the fly during comparison (never a
        // folded shadow copy of the file). For a case-sensitive search we compare raw bytes.
        val pattern = if (ignoreCase) foldBytes(needleBytes) else needleBytes
        val overlap = needleBytes.size - 1

        return flow {
            val reader = source.reader(overlap)
            while (true) {
                val chunk = reader.next() ?: break
                currentCoroutineContext().ensureActive() // once per chunk, not per byte
                scan(chunk, pattern, ignoreCase)
            }
        }.flowOn(Dispatchers.Default)
    }

    /** Naive first-byte-skip scan of one chunk, emitting owned matches as absolute offsets. */
    private suspend fun FlowCollector<Long>.scan(chunk: Chunk, pattern: ByteArray, ignoreCase: Boolean) {
        val data = chunk.data
        val from = chunk.from
        val end = from + chunk.validLen
        val ownedLen = chunk.ownedLen
        val base = chunk.base
        val n = pattern.size
        val first = pattern[0].toInt() and 0xFF

        var j = 0
        val lastStart = chunk.validLen - n
        while (j <= lastStart) {
            if (byteAt(data, from + j, from, end, ignoreCase) == first) {
                var k = 1
                while (k < n) {
                    if (byteAt(data, from + j + k, from, end, ignoreCase) != (pattern[k].toInt() and 0xFF)) break
                    k++
                }
                // Emit only matches starting in this chunk's owned region — the seam overlap is
                // re-scanned by the next chunk, so this is what keeps offsets duplicate-free.
                if (k == n && j < ownedLen) emit(base + j)
            }
            j++
        }
    }

    /** Folds the byte at [i] when [ignoreCase], else returns it raw (both as unsigned int). */
    private fun byteAt(data: ByteArray, i: Int, from: Int, end: Int, ignoreCase: Boolean): Int =
        if (ignoreCase) CaseFold.foldByteAt(data, i, from, end) else data[i].toInt() and 0xFF

    private fun foldBytes(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size)
        for (i in bytes.indices) out[i] = CaseFold.foldByteAt(bytes, i, 0, bytes.size).toByte()
        return out
    }

    // --- Line index (byte offsets; built lazily in one pass, off the main thread) ---

    /** Number of lines. Triggers the one-pass line-index build on first use. */
    fun lineCount(): Int = ensureLineIndex().size

    /** 1-based line number containing [offset] (binary search over line starts). */
    fun lineNumberAt(offset: Long): Int {
        val starts = ensureLineIndex()
        var lo = 0
        var hi = starts.size - 1
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] <= offset) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans + 1
    }

    /** Byte offset at which the 1-based [lineNumber] starts. */
    fun lineStartOffset(lineNumber: Int): Long {
        val starts = ensureLineIndex()
        return starts[(lineNumber - 1).coerceIn(0, starts.size - 1)]
    }

    /**
     * Char column (UTF-16 code units) of byte [offset] within its line — a display coordinate
     * derived from the byte offset, **not** a second match-offset space. Decodes only the line
     * prefix up to [offset], so cost is O(bytes before the match within its line). Lets a caller
     * highlight a match position directly instead of re-scanning the line with `indexOf`.
     */
    fun columnAt(offset: Long): Int {
        val lineStart = lineStartOffset(lineNumberAt(offset))
        val byteCol = (offset - lineStart).toInt()
        if (byteCol <= 0) return 0
        val prefix = ByteArray(byteCol)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(lineStart)
            raf.readFully(prefix)
        }
        return String(prefix, Charsets.UTF_8).length
    }

    /** Decodes only the [lineNumber]th line (1-based), stripping a trailing `\n` or `\r\n`. */
    fun lineText(lineNumber: Int): String {
        val starts = ensureLineIndex()
        val idx = lineNumber - 1
        if (idx < 0 || idx >= starts.size) return ""
        val start = starts[idx]
        val lineEnd = if (idx + 1 < starts.size) starts[idx + 1] else fileSize
        var len = (lineEnd - start).toInt()
        if (len <= 0) return ""
        val buf = ByteArray(len)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(buf, 0, len)
        }
        if (buf[len - 1] == '\n'.code.toByte()) {
            len--
            if (len > 0 && buf[len - 1] == '\r'.code.toByte()) len--
        }
        return String(buf, 0, len, Charsets.UTF_8)
    }

    @Synchronized
    private fun ensureLineIndex(): LongList {
        lineStarts?.let { return it }
        val starts = MutableLongList()
        starts.add(0L) // line 1 always starts at offset 0 (empty file -> single empty line)
        file.source().buffer().use { source ->
            val buf = ByteArray(64 * 1024)
            var pos = 0L
            while (true) {
                val read = source.read(buf)
                if (read < 0) break
                for (i in 0 until read) {
                    pos++
                    if (buf[i] == '\n'.code.toByte()) starts.add(pos)
                }
            }
        }
        return starts.also { lineStarts = it }
    }

    override fun close() {
        source.close()
        lineStarts = null
    }
}
