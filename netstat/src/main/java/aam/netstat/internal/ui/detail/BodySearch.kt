package aam.netstat.internal.ui.detail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okio.buffer
import okio.source
import java.io.File

/**
 * The two option chips of the body search bar — "Aa" (case) and ".*" (regex), off in design 3d
 * and both on in 3e. The default is the design's default: plain text, case-insensitive.
 */
internal data class BodySearchOptions(
    val caseSensitive: Boolean = false,
    val regex: Boolean = false,
) {
    /** The faint right-aligned mode label of the options row ("plain text" / "regex"). */
    val modeLabel: String get() = if (regex) "regex" else "plain text"
}

/**
 * One match in the file's **byte-offset space** — the single coordinate system the text-search
 * engine speaks. Regex matches vary in length, so the length travels with the offset instead of
 * being inferred from the needle.
 */
internal class ByteMatch(val offset: Long, val byteLength: Int)

/**
 * Compiles [query] as a [Regex] honouring [caseSensitive], or null when regex mode is off, the
 * query is empty, or the pattern doesn't compile — a half-typed pattern is normal while typing
 * and simply yields no matches.
 */
internal fun BodySearchOptions.compile(query: String?): Regex? {
    if (!regex || query.isNullOrEmpty()) return null
    val flags = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
    return runCatching { Regex(query, flags) }.getOrNull()
}

/** Bound on one regex segment — a minified body is a single endless "line". */
private const val REGEX_SEGMENT_BYTES = 1L shl 20

private const val NEWLINE = '\n'.code.toByte()

/**
 * Emits [pattern]'s matches over [file] as byte offsets, the same offset space
 * `FileTextSearcher` uses, so the viewers can swap engines without a second coordinate system.
 *
 * The file is walked in newline-terminated segments capped at [REGEX_SEGMENT_BYTES] and each
 * segment is matched as one string, so a match never spans a segment boundary — an accepted limit
 * for pathological single-line inputs. Matches arrive in ascending offset order, which is what the
 * viewers' row grouping relies on.
 */
internal fun regexMatches(file: File, pattern: Regex, cap: Int): Flow<ByteMatch> = flow {
    var segmentStart = 0L
    var emitted = 0
    file.source().buffer().use { source ->
        while (emitted < cap) {
            currentCoroutineContext().ensureActive() // once per segment, not per match
            val nl = source.indexOf(NEWLINE, 0L, REGEX_SEGMENT_BYTES)
            val segment = when {
                nl >= 0L -> source.readByteArray(nl + 1)
                source.request(REGEX_SEGMENT_BYTES) -> source.readByteArray(REGEX_SEGMENT_BYTES)
                else -> source.readByteArray()
            }
            if (segment.isEmpty()) break
            val text = String(segment, Charsets.UTF_8)
            // findAll yields non-overlapping matches in ascending order, so the char→byte cursor
            // only ever moves forward: one linear walk instead of re-encoding every prefix.
            var charCursor = 0
            var byteCursor = 0
            for (match in pattern.findAll(text)) {
                if (match.value.isEmpty()) continue
                byteCursor += text.substring(charCursor, match.range.first).toByteArray(Charsets.UTF_8).size
                charCursor = match.range.first
                emit(ByteMatch(segmentStart + byteCursor, match.value.toByteArray(Charsets.UTF_8).size))
                if (++emitted >= cap) break
            }
            segmentStart += segment.size
        }
    }
}.flowOn(Dispatchers.Default)
