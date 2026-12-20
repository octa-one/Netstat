package aam.netstat.internal.ui.detail.json

import aam.netstat.internal.ui.detail.BodyDocuments
import aam.netstat.internal.ui.detail.BodyLoading
import aam.netstat.internal.ui.detail.BodyViewState
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.CodeSurfaceInset
import aam.netstat.internal.ui.detail.PlainTextBody
import aam.netstat.internal.ui.detail.VirtualizedBodyViewer
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.detail.hitsByItem
import aam.netstat.internal.ui.detail.hitsOnScreen
import aam.netstat.internal.ui.detail.rememberBodyDocuments
import aam.netstat.internal.ui.detail.rememberBodyViewState
import aam.netstat.internal.ui.theme.CodeFontSize
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt

/**
 * The JSON tree view. The document, its folds and the search over it live in [documents], the query and
 * the wrap toggle in [state], both a ViewModel's — this composable draws the rows on screen and nothing else.
 * A body that does not parse is shown as text, from its [file] when it has one.
 */
@Composable
internal fun JsonViewer(
    body: ByteArray,
    state: BodyViewState,
    documents: BodyDocuments,
    modifier: Modifier = Modifier,
    file: File? = null,
    bottomInset: Dp = 0.dp,
) {
    val colors = syntaxColors()
    val query = state.activeQuery
    val options = state.options
    val document = documents.json
    val hitTint = NetstatColors.SearchHighlight

    LaunchedEffect(body) { document.load(body) }

    if (document.parse == JsonParseResult.Failed) {
        if (file != null) VirtualizedBodyViewer(file, state, modifier, bottomInset) else PlainTextBody(body, state, modifier, bottomInset)
        return
    }

    val lines = document.lines
    if (lines.isEmpty()) {
        BodyLoading(modifier)
        return
    }

    val lazyListState = rememberLazyListState()

    val hits = documents.search.hitsOnScreen(lines, state, lazyListState) { rangesIn ->
        hitsByItem(lines.size) { rangesIn(lines[it].plainText()).size }
    }
    val currentMatchLine = hits?.items?.getOrNull(state.currentMatchIndex)

    CodeSurface(modifier, scrolls = true) {
        SelectionContainer {
            LazyColumn(
                state = lazyListState,
                contentPadding = PaddingValues(top = CodeSurfaceInset, bottom = CodeSurfaceInset + bottomInset),
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (state.wrapLines) this else horizontalScroll(rememberScrollState()) },
            ) {
                itemsIndexed(lines, key = { _, line -> line.listKey }) { index, line ->
                    // The only thing that tints a row is a search hit. Tapping used to tint the
                    // line too, which reads as a second, competing kind of match — and on a tree
                    // whose rows are already coloured by token it is one colour too many.
                    val rowBg = if (currentMatchLine == index) {
                        NetstatColors.CurrentMatchRow
                    } else {
                        Color.Transparent
                    }

                    // Fixed line-number gutter (does not shift with indentation)
                    CodeRow(
                        gutter = "${index + 1}",
                        modifier = Modifier
                            .background(rowBg)
                            // Only a foldable line is a target, and it gets no ripple: the fold
                            // itself is the feedback, and a ripple washing over syntax colouring
                            // reads as the row changing meaning.
                            .then(
                                if (line.isCollapsible) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { document.toggleCollapsed(line.nodeId) }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        // Code content: indent only this part, keep the glyph inline
                        Row(modifier = Modifier.padding(start = (line.depth * 14).dp)) {
                            if (line.isCollapsible) {
                                FoldGlyph(collapsed = document.isCollapsed(line.nodeId))
                                Spacer(Modifier.width(5.dp))
                            }
                            // The only place a line becomes text: this row, while it is on screen.
                            val rendered = remember(line, colors) { line.render(colors) }
                            Text(
                                text = remember(rendered, query, options, hitTint) {
                                    highlightSearch(rendered, query, options, hitTint)
                                },
                                // Syntax-highlight SpanStyles carry per-token color; keep the base color unspecified.
                                style = NetstatType.Code.copy(color = Color.Unspecified),
                                // The line the fold triangle is positioned against — see [FoldGlyph].
                                modifier = Modifier.alignByBaseline(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The fold affordance of a container line: a triangle, down when open and along the reading
 * direction when shut.
 *
 * Drawn rather than typed. It used to be the `▸` / `▾` characters, which are whatever the mono font
 * happens to contain — sharp, thin, and sized to the text rather than to the control.
 *
 * It is aligned against the brace it belongs to and not against the row, whose middle is not the
 * brace's and which may be several lines high. Both this and the code share one alignment
 * line — the text's baseline — and the triangle's middle is lifted [CodeMidAboveBaseline] above it,
 * which is where the middle of a brace is. Being derived from the font size, it follows the
 * reader's text-size setting, and it lands on the *first* line of a value that wraps.
 */
@Composable
private fun RowScope.FoldGlyph(collapsed: Boolean) {
    // Shut points the way the language reads, so the sign follows the layout direction rather than
    // relying on a mirrored asset that the rotation would mirror a second time.
    val shutAngle = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
    val liftPx = with(LocalDensity.current) { CodeMidAboveBaseline.toPx() }
    val tint = NetstatColors.TextFaint
    Spacer(
        Modifier
            .size(FoldGlyphSize)
            .alignBy { placeable -> (placeable.measuredHeight / 2f + liftPx).roundToInt() }
            .rotate(if (collapsed) shutAngle else 0f)
            // Built in the cache block, not the draw block: the path and its stroke depend on the
            // size and the colour and on nothing else, so they survive every frame the list
            // scrolls — and this draws on a row of a list that is scrolled a lot.
            .drawWithCache {
                val w = size.width
                val h = size.height
                val triangle = Path().apply {
                    moveTo(w * 0.15f, h * 0.32f)
                    lineTo(w * 0.85f, h * 0.32f)
                    lineTo(w * 0.50f, h * 0.68f)
                    close()
                }
                // The corners: a filled polygon has no radius, so the same outline is stroked in
                // the same colour with a round join. That grows the shape by half the stroke width
                // and rounds all three corners by that much.
                val rounding = Stroke(width = w * 0.16f, join = StrokeJoin.Round, cap = StrokeCap.Round)
                onDrawBehind {
                    drawPath(triangle, tint)
                    drawPath(triangle, tint, style = rounding)
                }
            },
    )
}

/**
 * Box the triangle is drawn in. Under the mono face's cap height on purpose: it marks a line, it is
 * not a character of it, and the row it sits on is already carrying six syntax colours.
 */
private val FoldGlyphSize = 9.dp

/**
 * Roughly half the cap height of the mono face — how far above the baseline the middle of a `{`
 * sits, and therefore where the fold triangle's middle belongs.
 */
private val CodeMidAboveBaseline = CodeFontSize * 0.35f

// --- Previews ---
// Note: the parse runs off the composition, so the static preview shows the loading state;
// use interactive mode to see the rendered tree.

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 400)
@Composable
private fun JsonViewerPreview() {
    NetstatTheme {
        JsonViewer(
            body = """{"id":1,"name":"John","tags":["a","b"],"address":{"city":"Berlin","zip":"10115"}}""".toByteArray(),
            state = rememberBodyViewState(),
            documents = rememberBodyDocuments(),
        )
    }
}
