package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.util.textsearch.FileTextSearcher
import androidx.collection.IntList
import androidx.collection.LongList
import androidx.collection.MutableIntList
import androidx.collection.MutableLongList
import androidx.collection.emptyIntList
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private const val SEARCH_DEBOUNCE_MS = 120L

/** Cap resolved matches — navigating past a few thousand hits is impractical anyway. */
private const val MATCH_CAP = 5_000

/** Cap a wrapped row's decode; wrap rows are already ~viewport width so this rarely bites. */
private const val MAX_LINE_CHARS = 5_000

/** Upper bound on bytes read per row (covers [MAX_LINE_CHARS] worst-case 4-byte chars). */
private const val MAX_ROW_READ_BYTES = 20_000

/** Wrap-mode fallback when the monospace advance can't be measured yet. */
private const val FALLBACK_FIT_COLS = 80

/** Extra columns rendered beyond the viewport so partial left/right glyphs scroll in smoothly. */
private const val SLICE_OVERSCAN_COLS = 2

private val GutterWidth = 34.dp
private val GutterGap = 12.dp

/**
 * Byte-offset index of *display rows*. A row is a logical line (split on `\n`) further soft-wrapped
 * every `wrapCols` characters, so a giant minified line becomes many bounded rows a LazyColumn can
 * virtualize. Built in one pass with no decoding — char counting keys off UTF-8 lead bytes, wrap
 * boundaries always land on a char start. Wrap mode passes a viewport-fit column count; regular
 * (horizontal-scroll) mode passes `Int.MAX_VALUE`, so rows == logical lines and nothing is chopped.
 * `wrapCols` is the soft-wrap column width passed to [build].
 */
internal class WrapIndex private constructor(
    private val rowStart: LongList,
    private val rowLine: IntList,
    private val fileSize: Long,
    /** Longest row in characters — the horizontal scroll extent in regular mode. */
    val maxRowChars: Int,
    /** No byte ≥ 0x80 anywhere → pure ASCII, so byte offset == char column (direct-seek slicing). */
    val singleByte: Boolean,
    /**
     * Any 3+ byte UTF-8 sequence (lead ≥ 0xE0 → codepoint ≥ U+0800: CJK, emoji, …). JetBrains Mono
     * has no glyph for those, so they fall back to a variable-advance system font and the
     * fixed-advance slicing can't align — regular mode uses the full-line renderer instead.
     * ASCII and 2-byte scripts (Latin-ext, Cyrillic, Greek) stay on the fixed-advance path.
     */
    val hasWideGlyph: Boolean,
) {
    val rowCount: Int get() = rowStart.size
    fun start(i: Int): Long = rowStart[i]
    fun end(i: Int): Long = if (i + 1 < rowStart.size) rowStart[i + 1] else fileSize
    fun lineNumber(i: Int): Int = rowLine[i]
    fun isFirstOfLine(i: Int): Boolean = i == 0 || rowLine[i] != rowLine[i - 1]

    /** Row index (LazyColumn item) containing byte [offset]. */
    fun rowAt(offset: Long): Int {
        var lo = 0
        var hi = rowStart.size - 1
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (rowStart[mid] <= offset) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    companion object {
        fun build(file: File, wrapCols: Int): WrapIndex {
            val starts = MutableLongList()
            val lines = MutableIntList()
            starts.add(0L)
            lines.add(1)
            var pos = 0L
            var lineCounter = 0 // newlines seen so far
            var charsInRow = 0
            var maxRowChars = 0
            var prevNewline = false
            var anyHighByte = false
            var anyWideLead = false
            file.source().buffer().use { source ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = source.read(buf)
                    if (read < 0) break
                    for (idx in 0 until read) {
                        val b = buf[idx].toInt() and 0xFF
                        if (b >= 0x80) anyHighByte = true
                        if (b >= 0xE0) anyWideLead = true // 3+ byte UTF-8 lead (≥ U+0800)
                        val isCharStart = (b and 0xC0) != 0x80 // not a UTF-8 continuation byte
                        if (pos > 0) {
                            val hardBreak = prevNewline
                            val softBreak = !prevNewline && isCharStart && charsInRow >= wrapCols
                            if (hardBreak || softBreak) {
                                if (charsInRow > maxRowChars) maxRowChars = charsInRow
                                starts.add(pos)
                                lines.add(lineCounter + 1)
                                charsInRow = 0
                            }
                        }
                        if (isCharStart) charsInRow++
                        prevNewline = b == 0x0A
                        if (b == 0x0A) lineCounter++
                        pos++
                    }
                }
            }
            if (charsInRow > maxRowChars) maxRowChars = charsInRow
            return WrapIndex(
                rowStart = starts,
                rowLine = lines,
                fileSize = pos,
                maxRowChars = maxRowChars,
                singleByte = !anyHighByte,
                hasWideGlyph = anyWideLead,
            )
        }
    }
}

/**
 * Collected search state: byte offsets grouped by display row, held as two parallel ascending
 * lists (row keys + per-row offsets). The search emits offsets in file order and rowAt is
 * monotonic, so the lists are built sorted in one pass — no map, no sort. Row lookup during
 * render is a binary search on the row keys.
 */
private class MatchState(
    private val matchRows: IntList,
    private val offsetsByRow: List<LongList>,
) {
    /** Number of matching rows (search navigation steps through rows). */
    val rowCount: Int get() = matchRows.size

    /** The display row of the [matchIndex]-th matching row, or null when out of range. */
    fun rowAt(matchIndex: Int): Int? =
        if (matchIndex in 0 until matchRows.size) matchRows[matchIndex] else null

    /** Match offsets inside display row [row], or null if the row has no matches. */
    fun offsetsFor(row: Int): LongList? {
        var lo = 0
        var hi = matchRows.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val v = matchRows[mid]
            when {
                v < row -> lo = mid + 1
                v > row -> hi = mid - 1
                else -> return offsetsByRow[mid]
            }
        }
        return null
    }

    companion object {
        val EMPTY = MatchState(emptyIntList(), emptyList())
    }
}

@Composable
internal fun VirtualizedBodyViewer(
    file: File,
    params: RenderParams,
    modifier: Modifier = Modifier,
    currentMatchIndex: Int = 0,
    onMatchesChanged: (Int) -> Unit = {},
) {
    val searcher = remember(file.absolutePath) { FileTextSearcher(file) }
    DisposableEffect(searcher) { onDispose { searcher.close() } }

    // #FBFBFE code surface with a 1px top divider and 10dp vertical padding (design 1e/1f).
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            // Monospace advance: measure a run and divide (fixed-width font).
            val charWidthPx = remember(measurer) {
                (measurer.measure("0".repeat(50), NetstatType.Code).size.width / 50f).coerceAtLeast(1f)
            }
            val gutterPx = with(density) { GutterWidth.roundToPx() + GutterGap.roundToPx() }
            val contentWidthPx = (constraints.maxWidth - gutterPx).coerceAtLeast(1).toFloat()

            // Wrap mode fits the viewport; regular mode never chops (rows == lines) and pans instead.
            val wrapCols = remember(constraints.maxWidth, params.lineBreak, charWidthPx) {
                if (!params.lineBreak) {
                    Int.MAX_VALUE
                } else if (charWidthPx <= 1f) {
                    FALLBACK_FIT_COLS
                } else {
                    ((contentWidthPx / charWidthPx).toInt() - 1).coerceAtLeast(8)
                }
            }

            val wrapIndex by produceState<WrapIndex?>(null, file.absolutePath, wrapCols) {
                value = null
                value = withContext(Dispatchers.Default) { WrapIndex.build(file, wrapCols) }
            }
            val index = wrapIndex ?: return@BoxWithConstraints

            // Incremental search → byte offsets grouped by display row. produceState relaunches on a
            // query change (cancels the prior scan); the leading delay debounces.
            val query = params.searchQuery
            val matchState by produceState(MatchState.EMPTY, index, query) {
                value = if (query.isNullOrEmpty()) {
                    MatchState.EMPTY
                } else {
                    withContext(Dispatchers.Default) {
                        delay(SEARCH_DEBOUNCE_MS.milliseconds)
                        val rows = MutableIntList()
                        val offsets = ArrayList<MutableLongList>()
                        var total = 0
                        searcher.search(query, ignoreCase = true)
                            .takeWhile { total < MATCH_CAP }
                            .collect { offset ->
                                // Offsets arrive ascending, so the row either extends the last
                                // group or starts a new one — the lists stay sorted for free.
                                val row = index.rowAt(offset)
                                if (rows.isEmpty() || rows[rows.size - 1] != row) {
                                    rows.add(row)
                                    offsets.add(MutableLongList())
                                }
                                offsets[offsets.size - 1].add(offset)
                                total++
                            }
                        MatchState(rows, offsets)
                    }
                }
            }
            LaunchedEffect(matchState) { onMatchesChanged(matchState.rowCount) }

            when {
                params.lineBreak ->
                    WrapBody(file, index, matchState, currentMatchIndex, query)
                // CJK/emoji fall back to a variable-advance font — fixed-advance slicing can't align.
                index.hasWideGlyph ->
                    FullLineBody(file, index, matchState, currentMatchIndex, query)
                else ->
                    SlicedBody(file, index, matchState, currentMatchIndex, query, charWidthPx, contentWidthPx)
            }
        }
    }
}

// --- Wrap mode: sub-rows fit the viewport, one Text per row, selection enabled. ---

@Composable
private fun WrapBody(
    file: File,
    index: WrapIndex,
    matchState: MatchState,
    currentMatchIndex: Int,
    query: String?,
) {
    val lazyListState = rememberLazyListState()
    LaunchedEffect(currentMatchIndex, matchState) {
        matchState.rowAt(currentMatchIndex)?.let { lazyListState.animateScrollToItem(it) }
    }

    SelectionContainer {
        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(vertical = 10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(count = index.rowCount, contentType = { "row" }) { i ->
                val content = remember(index, i) { readRow(file, index, i) }
                val rowMatches = matchState.offsetsFor(i)
                val annotated = remember(content.text, rowMatches, query) {
                    buildRowHighlight(content, rowMatches, query?.length ?: 0)
                }
                RowFrame(
                    gutter = if (index.isFirstOfLine(i)) index.lineNumber(i).toString() else "",
                    isCurrentMatch = matchState.rowAt(currentMatchIndex) == i,
                    isMatch = rowMatches != null,
                ) {
                    Text(
                        text = annotated,
                        style = NetstatType.Code,
                        // Rows are pre-split to ~wrapCols by WrapIndex; allow soft-wrap as a safety
                        // net so an estimate-off row spills to a 2nd visual line instead of clipping.
                        softWrap = true,
                    )
                }
            }
        }
    }
}

// --- Regular mode: one aligned row per line, only the visible columns are rendered. ---

@Composable
private fun SlicedBody(
    file: File,
    index: WrapIndex,
    matchState: MatchState,
    currentMatchIndex: Int,
    query: String?,
    charWidthPx: Float,
    contentWidthPx: Float,
) {
    var offsetX by remember(index) { mutableFloatStateOf(0f) }
    val maxScroll = remember(index, charWidthPx, contentWidthPx) {
        (index.maxRowChars * charWidthPx - contentWidthPx).coerceAtLeast(0f)
    }
    val scrollState = rememberScrollableState { delta ->
        val next = (offsetX - delta).coerceIn(0f, maxScroll)
        val consumed = offsetX - next
        offsetX = next
        consumed
    }
    // Recompose the visible slices only when the first visible column changes (once per char width),
    // not on every drag pixel — the sub-pixel pan is applied in the layout phase (offset {}).
    val firstCol by remember(charWidthPx) { derivedStateOf { (offsetX / charWidthPx).toInt().coerceAtLeast(0) } }
    val visibleCols = remember(contentWidthPx, charWidthPx) {
        (ceil(contentWidthPx / charWidthPx).toInt() + SLICE_OVERSCAN_COLS).coerceAtLeast(1)
    }

    val lazyListState = rememberLazyListState()
    LaunchedEffect(currentMatchIndex, matchState) {
        val row = matchState.rowAt(currentMatchIndex)
        if (row != null) {
            lazyListState.animateScrollToItem(row)
            // Pan horizontally so the match is on screen. Column == byte only for pure ASCII; for
            // 2-byte scripts the byte offset overshoots, so skip auto-pan there (user pans manually).
            // Offsets are appended in scan order (ascending), so first() is the row's minimum.
            val matchOffset = matchState.offsetsFor(row)?.first()
            if (index.singleByte && matchOffset != null) {
                val col = (matchOffset - index.start(row)).toInt().coerceAtLeast(0)
                offsetX = (col * charWidthPx - contentWidthPx / 3f).coerceIn(0f, maxScroll)
            }
        }
    }

    LazyColumn(
        state = lazyListState,
        contentPadding = PaddingValues(vertical = 10.dp),
        modifier = Modifier.fillMaxSize().scrollable(scrollState, Orientation.Horizontal),
    ) {
        items(count = index.rowCount, contentType = { "row" }) { i ->
            val slice = remember(index, i, firstCol, visibleCols) {
                readSlice(file, index.start(i), index.end(i), firstCol, visibleCols, index.singleByte)
            }
            val rowMatches = matchState.offsetsFor(i)
            val annotated = remember(slice.text, slice.startByte, rowMatches, query) {
                buildSliceHighlight(slice, rowMatches, query?.length ?: 0)
            }
            RowFrame(
                gutter = index.lineNumber(i).toString(), // rows == lines here
                isCurrentMatch = matchState.rowAt(currentMatchIndex) == i,
                isMatch = rowMatches != null,
            ) {
                Box(Modifier.fillMaxWidth().clipToBounds()) {
                    Text(
                        text = annotated,
                        style = NetstatType.Code,
                        softWrap = false,
                        maxLines = 1,
                        // Position the slice at its true column, panned by the live scroll offset.
                        modifier = Modifier.offset {
                            IntOffset((firstCol * charWidthPx - offsetX).roundToInt(), 0)
                        },
                    )
                }
            }
        }
    }
}

// --- Wide-glyph fallback (CJK/emoji): one full Text per line + horizontal scroll, selection on. ---

@Composable
private fun FullLineBody(
    file: File,
    index: WrapIndex,
    matchState: MatchState,
    currentMatchIndex: Int,
    query: String?,
) {
    val lazyListState = rememberLazyListState()
    LaunchedEffect(currentMatchIndex, matchState) {
        matchState.rowAt(currentMatchIndex)?.let { lazyListState.animateScrollToItem(it) }
    }

    SelectionContainer {
        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(vertical = 10.dp),
            modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),
        ) {
            items(count = index.rowCount, contentType = { "row" }) { i ->
                // Compose lays out CJK with its own (variable) advances → alignment stays correct.
                val content = remember(index, i) { readRow(file, index, i) }
                val rowMatches = matchState.offsetsFor(i)
                val annotated = remember(content.text, rowMatches, query) {
                    buildRowHighlight(content, rowMatches, query?.length ?: 0)
                }
                RowFrame(
                    gutter = index.lineNumber(i).toString(), // rows == lines here
                    isCurrentMatch = matchState.rowAt(currentMatchIndex) == i,
                    isMatch = rowMatches != null,
                ) {
                    Text(text = annotated, style = NetstatType.Code, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}

/** Shared row chrome: match tint + line-number gutter, then [content]. */
@Composable
private fun RowFrame(
    gutter: String,
    isCurrentMatch: Boolean,
    isMatch: Boolean,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    isCurrentMatch -> Modifier.background(CurrentMatchTint)
                    isMatch -> Modifier.background(MatchTint)
                    else -> Modifier
                },
            ),
    ) {
        DisableSelection {
            Text(
                text = gutter,
                // LineNumber preset omits lineHeight; keep 24.sp so gutter aligns with the code rows.
                style = NetstatType.LineNumber.copy(lineHeight = 24.sp),
                textAlign = TextAlign.End,
                modifier = Modifier.width(GutterWidth).padding(end = GutterGap),
            )
        }
        content()
    }
}

/** Decoded content of one display row plus the bytes needed to map match offsets to char columns. */
private class RowContent(val bytes: ByteArray, val text: String, val rowStart: Long)

/** Reads row [i]'s byte window, decodes it (trailing `\n`/`\r\n` stripped), capped for display. */
private fun readRow(file: File, index: WrapIndex, i: Int): RowContent {
    val start = index.start(i)
    val end = index.end(i)
    val readLen = minOf(end - start, MAX_ROW_READ_BYTES.toLong()).toInt()
    val bytes = ByteArray(readLen)
    if (readLen > 0) {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(bytes)
        }
    }
    var e = readLen
    if (e > 0 && bytes[e - 1] == '\n'.code.toByte()) {
        e--
        if (e > 0 && bytes[e - 1] == '\r'.code.toByte()) e--
    }
    var text = String(bytes, 0, e, Charsets.UTF_8)
    if (text.length > MAX_LINE_CHARS) text = text.substring(0, MAX_LINE_CHARS)
    return RowContent(bytes, text, start)
}

/** A visible column slice of a line: [text] (from raw [bytes]) starting at absolute byte [startByte]. */
private class SliceContent(val bytes: ByteArray, val text: String, val startByte: Long)

private val EmptySlice = SliceContent(ByteArray(0), "", 0L)

/** Cap on bytes walked to locate a char-based slice; far-right columns of a huge multibyte line degrade. */
private const val CHAR_SCAN_CAP = 1 shl 18 // 256 KB

/** UTF-8 sequence length from a lead byte. */
private fun utf8Len(lead: Int): Int = when {
    lead < 0x80 -> 1
    lead < 0xE0 -> 2
    lead < 0xF0 -> 3
    else -> 4
}

/**
 * Reads only the visible column window `[firstCol, firstCol + visibleCols)` of a line for display —
 * far cheaper than decoding the whole line. Two strategies:
 *  - [singleByte] (pure ASCII): byte offset == char column, so seek directly — O(viewport).
 *  - otherwise (2-byte scripts, e.g. Cyrillic): walk codepoints from the line start to the column —
 *    O(firstCol), fine for realistically-sized lines. Reads at most [CHAR_SCAN_CAP] bytes.
 * A trailing `\n`/`\r\n` is stripped when the slice reaches the line end.
 */
private fun readSlice(
    file: File,
    lineStart: Long,
    lineEnd: Long,
    firstCol: Int,
    visibleCols: Int,
    singleByte: Boolean,
): SliceContent {
    if (lineEnd <= lineStart) return EmptySlice
    return if (singleByte) {
        readSliceByByte(file, lineStart, lineEnd, firstCol, visibleCols)
    } else {
        readSliceByChar(file, lineStart, lineEnd, firstCol, visibleCols)
    }
}

/** Pure-ASCII path: column == byte, so seek straight to the window. */
private fun readSliceByByte(file: File, lineStart: Long, lineEnd: Long, firstCol: Int, visibleCols: Int): SliceContent {
    val from = (lineStart + firstCol).coerceIn(lineStart, lineEnd)
    val to = (from + visibleCols).coerceAtMost(lineEnd)
    if (to <= from) return SliceContent(ByteArray(0), "", from)
    val len = (to - from).toInt()
    val bytes = ByteArray(len)
    RandomAccessFile(file, "r").use { raf ->
        raf.seek(from)
        raf.readFully(bytes)
    }
    var e = len
    if (to == lineEnd && bytes[e - 1] == '\n'.code.toByte()) {
        e--
        if (e > 0 && bytes[e - 1] == '\r'.code.toByte()) e--
    }
    val out = if (e == len) bytes else bytes.copyOf(e)
    return SliceContent(out, String(out, Charsets.UTF_8), from)
}

/** Multibyte single-width path (Cyrillic, …): walk codepoints from the line start to the column. */
private fun readSliceByChar(file: File, lineStart: Long, lineEnd: Long, firstCol: Int, visibleCols: Int): SliceContent {
    val readLen = minOf(lineEnd - lineStart, CHAR_SCAN_CAP.toLong()).toInt()
    val buf = ByteArray(readLen)
    RandomAccessFile(file, "r").use { raf ->
        raf.seek(lineStart)
        raf.readFully(buf)
    }
    // Walk to the first visible column.
    var i = 0
    var col = 0
    while (i < readLen && col < firstCol) {
        i += utf8Len(buf[i].toInt() and 0xFF)
        col++
    }
    val startByteInBuf = i
    // Walk visibleCols more columns.
    var shown = 0
    while (i < readLen && shown < visibleCols) {
        i += utf8Len(buf[i].toInt() and 0xFF)
        shown++
    }
    var e = i.coerceAtMost(readLen)
    val reachedLineEnd = lineStart + e >= lineEnd
    if (reachedLineEnd && e > startByteInBuf && buf[e - 1] == '\n'.code.toByte()) {
        e--
        if (e > startByteInBuf && buf[e - 1] == '\r'.code.toByte()) e--
    }
    if (e <= startByteInBuf) return SliceContent(ByteArray(0), "", lineStart + startByteInBuf)
    val out = buf.copyOfRange(startByteInBuf, e)
    return SliceContent(out, String(out, Charsets.UTF_8), lineStart + startByteInBuf)
}

/**
 * Highlights a wrapped row's matches directly from their byte offsets — no `indexOf` re-scan, same
 * matcher the count/navigation used. Each offset's byte column is converted to a char column by
 * decoding only the row prefix; span length is the needle's char count ([queryLen]) since folding
 * is length-preserving per codepoint.
 */
private fun buildRowHighlight(content: RowContent, matches: LongList?, queryLen: Int): AnnotatedString {
    if (matches == null || matches.isEmpty() || queryLen == 0) return AnnotatedString(content.text)
    val bytes = content.bytes
    val textLen = content.text.length
    return buildAnnotatedString {
        append(content.text)
        matches.forEach { offset ->
            val byteCol = (offset - content.rowStart).toInt()
            if (byteCol >= 0 && byteCol <= bytes.size) {
                val startChar = if (byteCol == 0) 0 else String(bytes, 0, byteCol, Charsets.UTF_8).length
                if (startChar < textLen) {
                    addStyle(HighlightStyle, startChar, (startChar + queryLen).coerceAtMost(textLen))
                }
            }
        }
    }
}

/** Highlights matches that fall inside a visible slice; the byte offset is mapped to a char column. */
private fun buildSliceHighlight(slice: SliceContent, matches: LongList?, queryLen: Int): AnnotatedString {
    if (matches == null || matches.isEmpty() || queryLen == 0) return AnnotatedString(slice.text)
    val bytes = slice.bytes
    val textLen = slice.text.length
    return buildAnnotatedString {
        append(slice.text)
        matches.forEach { offset ->
            val byteInSlice = (offset - slice.startByte).toInt()
            if (byteInSlice >= 0 && byteInSlice < bytes.size) {
                val startChar = if (byteInSlice == 0) 0 else String(bytes, 0, byteInSlice, Charsets.UTF_8).length
                if (startChar < textLen) {
                    addStyle(HighlightStyle, startChar, (startChar + queryLen).coerceAtMost(textLen))
                }
            }
        }
    }
}

private val HighlightStyle = SpanStyle(background = SearchHighlightColor)

/** Row tint for the current search match; [MatchTint] marks the other (non-focused) matches. */
private val CurrentMatchTint = Color(0xFFFFF3D6)
private val MatchTint = Color(0x33FFDF9E)
