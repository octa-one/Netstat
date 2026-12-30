package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.detail.WrapIndex.Companion.build
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.collection.IntList
import androidx.collection.LongList
import androidx.collection.MutableIntList
import androidx.collection.MutableLongList
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import okio.buffer
import okio.source

/** Cap a wrapped row's decode; wrap rows are already ~viewport width so this rarely bites. */
private const val MAX_LINE_CHARS = 5_000

/** Upper bound on bytes read per row (covers [MAX_LINE_CHARS] worst-case 4-byte chars). */
private const val MAX_ROW_READ_BYTES = 20_000

/** Wrap-mode fallback when the monospace advance can't be measured yet. */
private const val FALLBACK_FIT_COLS = 80

/** Extra columns rendered beyond the viewport so partial left/right glyphs scroll in smoothly. */
private const val SLICE_OVERSCAN_COLS = 2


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

    /** Logical lines in the file — the "N of M lines" footer of design 2f. */
    val lineCount: Int get() = if (rowLine.isEmpty()) 0 else rowLine[rowLine.size - 1]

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
 * The screen's [ByteMatches] projected onto the display rows of one [WrapIndex] — one entry **per
 * occurrence** (the design's "3/17" counts hits, not rows). Three parallel ascending lists: the
 * display row, the byte offset and the byte length of each match.
 *
 * This is the half of a search that a rotation legitimately invalidates: the offsets are a property
 * of the file and live in the ViewModel, the rows are a property of the viewport and are re-derived
 * here — a binary search per match, against a scan of the whole file.
 */
private class MatchState(
    private val rows: IntList,
    private val offsets: LongList,
    private val lengths: IntList,
) {
    /** Total occurrences — the denominator of the match counter. */
    val total: Int get() = offsets.size

    /** Display row of the [matchIndex]-th occurrence, or null when out of range. */
    fun rowOf(matchIndex: Int): Int? = if (matchIndex in 0 until rows.size) rows[matchIndex] else null

    /** Byte offset of the [matchIndex]-th occurrence, or null when out of range. */
    fun offsetOf(matchIndex: Int): Long? = if (matchIndex in 0 until offsets.size) offsets[matchIndex] else null

    fun offsetAt(i: Int): Long = offsets[i]
    fun lengthAt(i: Int): Int = lengths[i]

    /** Match indices inside display [row], or null if the row has none. */
    fun indicesIn(row: Int): IntRange? {
        var lo = 0
        var hi = rows.size - 1
        var first = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val v = rows[mid]
            if (v < row) {
                lo = mid + 1
            } else if (v > row) {
                hi = mid - 1
            } else {
                first = mid
                hi = mid - 1
            }
        }
        if (first < 0) return null
        var last = first
        while (last + 1 < rows.size && rows[last + 1] == row) last++
        return first..last
    }

    companion object {
        val EMPTY = MatchState(MutableIntList(), MutableLongList(), MutableIntList())

        /**
         * Assigns each match its display row. Offsets arrive ascending and `rowAt` is monotonic, so
         * the lists stay sorted for free — no map, no sort.
         */
        fun project(index: WrapIndex, matches: ByteMatches): MatchState {
            if (matches.total == 0) return EMPTY
            val rows = MutableIntList(matches.total)
            for (i in 0 until matches.total) rows.add(index.rowAt(matches.offsets[i]))
            return MatchState(rows, matches.offsets, matches.lengths)
        }
    }
}

/**
 * The file-backed body viewer. The two whole-file passes it needs — the display-row index and the
 * byte-offset search — are asked of [state], which owns them from the ViewModel; this composable
 * only projects their results onto the viewport it happens to have.
 */
@Composable
internal fun VirtualizedBodyViewer(
    file: File,
    state: BodyViewState,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    showLineFooter: Boolean = false,
) {
    val currentMatchIndex = state.currentMatchIndex

    // The code surface with a 1px top divider and 10dp vertical padding (design 1e/1f).
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.CodeSurface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            // Monospace advance: measure a run and divide (fixed-width font).
            val codeStyle = NetstatType.Code
            val charWidthPx = remember(measurer, codeStyle) {
                (measurer.measure("0".repeat(50), codeStyle).size.width / 50f).coerceAtLeast(1f)
            }
            val gutterPx = with(density) { CodeGutterWidth.roundToPx() + CodeGutterGap.roundToPx() }
            val contentWidthPx = (constraints.maxWidth - gutterPx).coerceAtLeast(1).toFloat()

            // Wrap mode fits the viewport; regular mode never chops (rows == lines) and pans instead.
            val wrapCols = remember(constraints.maxWidth, state.wrapLines, charWidthPx) {
                if (!state.wrapLines) {
                    Int.MAX_VALUE
                } else if (charWidthPx <= 1f) {
                    FALLBACK_FIT_COLS
                } else {
                    ((contentWidthPx / charWidthPx).toInt() - 1).coerceAtLeast(8)
                }
            }

            // Both passes are idempotent per key, so re-entering these effects after a
            // configuration change adopts the finished (or still-running) work instead of
            // restarting it. In regular mode wrapCols does not depend on the viewport at all.
            LaunchedEffect(file, wrapCols) { state.indexFile(file, wrapCols) }
            LaunchedEffect(file, state.query, state.options) { state.searchFile(file) }

            val index = state.wrapIndex ?: return@BoxWithConstraints
            val matchState = remember(index, state.fileMatches) {
                MatchState.project(index, state.fileMatches)
            }
            LaunchedEffect(matchState) { state.reportMatches(matchState.total) }

            val lazyListState = rememberLazyListState()
            val contentPadding = PaddingValues(top = CodeSurfaceInset, bottom = CodeSurfaceInset + bottomInset)

            Box(Modifier.fillMaxSize()) {
                when {
                    state.wrapLines ->
                        WrapBody(file, index, matchState, currentMatchIndex, lazyListState, contentPadding)
                    // CJK/emoji fall back to a variable-advance font — fixed-advance slicing can't align.
                    index.hasWideGlyph ->
                        FullLineBody(file, index, matchState, currentMatchIndex, lazyListState, contentPadding)
                    else ->
                        SlicedBody(
                            file, index, matchState, currentMatchIndex, lazyListState, contentPadding,
                            charWidthPx, contentWidthPx,
                        )
                }
                if (showLineFooter) {
                    LineCountFooter(
                        index = index,
                        lazyListState = lazyListState,
                        modifier = Modifier.align(Alignment.BottomStart).padding(bottom = bottomInset),
                    )
                }
            }
        }
    }
}

/** 2f's faint footer: "6 of 412,880 lines · scroll to load more" under the last visible row. */
@Composable
private fun LineCountFooter(index: WrapIndex, lazyListState: LazyListState, modifier: Modifier = Modifier) {
    val lastVisible by remember(index) {
        derivedStateOf { lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    val atEnd = lastVisible >= index.rowCount - 1
    val shown = index.lineNumber(lastVisible.coerceIn(0, index.rowCount - 1))
    Text(
        text = buildString {
            append("%,d of %,d lines".format(Locale.ROOT, shown, index.lineCount))
            if (!atEnd) append(" · scroll to load more")
        },
        style = NetstatType.Caption.copy(fontSize = 11.5.sp, fontStyle = FontStyle.Italic),
        modifier = modifier
            .fillMaxWidth()
            .background(NetstatColors.CodeSurface)
            .padding(start = CodeGutterWidth + CodeGutterGap, top = 6.dp, bottom = 8.dp, end = 14.dp),
    )
}

// --- Wrap mode: sub-rows fit the viewport, one Text per row, selection enabled. ---

@Composable
private fun WrapBody(
    file: File,
    index: WrapIndex,
    matchState: MatchState,
    currentMatchIndex: Int,
    lazyListState: LazyListState,
    contentPadding: PaddingValues,
) {
    // The rows build their spans inside `remember`, which cannot reach the palette from there.
    val hitTint = NetstatColors.SearchHighlight
    LaunchedEffect(currentMatchIndex, matchState) {
        matchState.rowOf(currentMatchIndex)?.let { lazyListState.animateScrollToItem(it) }
    }

    SelectionContainer {
        LazyColumn(
            state = lazyListState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            items(count = index.rowCount, contentType = { "row" }) { i ->
                val content = remember(index, i) { readRow(file, index, i) }
                val rowMatches = matchState.indicesIn(i)
                val annotated = remember(content.text, rowMatches, matchState, hitTint) {
                    buildHighlight(content.bytes, content.text, content.rowStart, matchState, rowMatches, hitTint)
                }
                RowFrame(
                    gutter = if (index.isFirstOfLine(i)) index.lineNumber(i).toString() else "",
                    isCurrentMatch = matchState.rowOf(currentMatchIndex) == i,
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
    lazyListState: LazyListState,
    contentPadding: PaddingValues,
    charWidthPx: Float,
    contentWidthPx: Float,
) {
    // The rows build their spans inside `remember`, which cannot reach the palette from there.
    val hitTint = NetstatColors.SearchHighlight
    // Saveable like the vertical LazyListState beside it: panning right and rotating should not
    // send the reader back to column 0 of a 4,000-column line.
    var offsetX by rememberSaveable(index) { mutableFloatStateOf(0f) }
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

    LaunchedEffect(currentMatchIndex, matchState) {
        val row = matchState.rowOf(currentMatchIndex)
        if (row != null) {
            lazyListState.animateScrollToItem(row)
            // Pan horizontally so the match is on screen. Column == byte only for pure ASCII; for
            // 2-byte scripts the byte offset overshoots, so skip auto-pan there (user pans manually).
            val matchOffset = matchState.offsetOf(currentMatchIndex)
            if (index.singleByte && matchOffset != null) {
                val col = (matchOffset - index.start(row)).toInt().coerceAtLeast(0)
                offsetX = (col * charWidthPx - contentWidthPx / 3f).coerceIn(0f, maxScroll)
            }
        }
    }

    LazyColumn(
        state = lazyListState,
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxSize().scrollable(scrollState, Orientation.Horizontal),
    ) {
        items(count = index.rowCount, contentType = { "row" }) { i ->
            val slice = remember(index, i, firstCol, visibleCols) {
                readSlice(file, index.start(i), index.end(i), firstCol, visibleCols, index.singleByte)
            }
            val rowMatches = matchState.indicesIn(i)
            val annotated = remember(slice.text, slice.startByte, rowMatches, matchState, hitTint) {
                buildHighlight(slice.bytes, slice.text, slice.startByte, matchState, rowMatches, hitTint)
            }
            RowFrame(
                gutter = index.lineNumber(i).toString(), // rows == lines here
                isCurrentMatch = matchState.rowOf(currentMatchIndex) == i,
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
    lazyListState: LazyListState,
    contentPadding: PaddingValues,
) {
    // The rows build their spans inside `remember`, which cannot reach the palette from there.
    val hitTint = NetstatColors.SearchHighlight
    LaunchedEffect(currentMatchIndex, matchState) {
        matchState.rowOf(currentMatchIndex)?.let { lazyListState.animateScrollToItem(it) }
    }

    SelectionContainer {
        LazyColumn(
            state = lazyListState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),
        ) {
            items(count = index.rowCount, contentType = { "row" }) { i ->
                // Compose lays out CJK with its own (variable) advances → alignment stays correct.
                val content = remember(index, i) { readRow(file, index, i) }
                val rowMatches = matchState.indicesIn(i)
                val annotated = remember(content.text, rowMatches, matchState, hitTint) {
                    buildHighlight(content.bytes, content.text, content.rowStart, matchState, rowMatches, hitTint)
                }
                RowFrame(
                    gutter = index.lineNumber(i).toString(), // rows == lines here
                    isCurrentMatch = matchState.rowOf(currentMatchIndex) == i,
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
    CodeRow(
        gutter = gutter,
        modifier = when {
            isCurrentMatch -> Modifier.background(NetstatColors.CurrentMatchRow)
            isMatch -> Modifier.background(NetstatColors.MatchRow)
            else -> Modifier
        },
        content = content,
    )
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
 * Highlights the matches falling inside one rendered run (a wrapped row or a visible slice)
 * directly from their byte offsets — no `indexOf` re-scan, same matcher the count/navigation used.
 * Both ends of a match are converted from byte columns to char columns by decoding only the run's
 * prefix, so a variable-length regex hit is marked exactly (plain search reports a constant length).
 */
private fun buildHighlight(
    bytes: ByteArray,
    text: String,
    baseByte: Long,
    matches: MatchState,
    range: IntRange?,
    highlight: Color,
): AnnotatedString {
    if (range == null || text.isEmpty()) return AnnotatedString(text)
    val style = SpanStyle(background = highlight)
    return buildAnnotatedString {
        append(text)
        for (i in range) {
            val startByte = (matches.offsetAt(i) - baseByte).toInt()
            if (startByte < 0 || startByte >= bytes.size) continue
            val endByte = (startByte + matches.lengthAt(i)).coerceAtMost(bytes.size)
            val startChar = if (startByte == 0) 0 else String(bytes, 0, startByte, Charsets.UTF_8).length
            val endChar = String(bytes, 0, endByte, Charsets.UTF_8).length.coerceAtMost(text.length)
            if (startChar < text.length && endChar > startChar) {
                addStyle(style, startChar, endChar)
            }
        }
    }
}

