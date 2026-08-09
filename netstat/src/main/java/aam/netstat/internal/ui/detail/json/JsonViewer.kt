package aam.netstat.internal.ui.detail.json

import aam.netstat.internal.ui.detail.BodyViewState
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.detail.rememberBodyViewState
import aam.netstat.internal.ui.detail.searchCount
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One occurrence inside the flattened tree: which rendered line it sits on. The counter and the
 * up/down navigation step through occurrences (design "3/17"), not lines, so a line holding two
 * hits contributes two entries.
 */
private class JsonMatch(val line: Int)

/**
 * The JSON tree view. The document and its folds live in [document] (a ViewModel's), the search and
 * wrap toggles in [state] — this composable draws the rows currently on screen and nothing else.
 */
@Composable
internal fun JsonViewer(
    body: ByteArray,
    state: BodyViewState,
    document: JsonDocumentState,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val isDark = isSystemInDarkTheme()
    val colors = if (isDark) SyntaxColors.Dark else SyntaxColors.Light
    val query = state.activeQuery
    val options = state.options
    val currentMatchIndex = state.currentMatchIndex

    LaunchedEffect(body) { document.load(body) }

    when (val result = document.parse) {
        is JsonParseResult.Loading -> {
            Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        is JsonParseResult.Failed -> {
            CodeSurface(modifier) {
                // Malformed JSON still searches — keep the counter honest instead of stale.
                LaunchedEffect(result.raw, query, options) {
                    state.reportMatches(searchCount(result.raw, query, options))
                }
                SelectionContainer {
                    Text(
                        text = highlightSearch(result.raw, query, options),
                        style = NetstatType.Code,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            return
        }
        is JsonParseResult.Success -> { /* continue below */ }
    }

    val lines = document.lines
    if (lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val lazyListState = rememberLazyListState()

    // Search: one entry per occurrence, in render order.
    val matches = remember(lines, query, options) {
        if (query.isNullOrBlank()) {
            emptyList()
        } else {
            buildList {
                lines.forEachIndexed { i, line ->
                    repeat(searchCount(line.plainText(), query, options)) { add(JsonMatch(i)) }
                }
            }
        }
    }

    LaunchedEffect(matches) { state.reportMatches(matches.size) }

    val currentMatchLine = matches.getOrNull(currentMatchIndex)?.line

    // Scroll to the current match
    LaunchedEffect(currentMatchIndex, matches) {
        currentMatchLine?.let { lazyListState.animateScrollToItem(it) }
    }

    CodeSurface(modifier) {
        SelectionContainer {
            LazyColumn(
                state = lazyListState,
                contentPadding = PaddingValues(bottom = bottomInset),
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (state.wrapLines) this else horizontalScroll(rememberScrollState()) },
            ) {
                itemsIndexed(lines, key = { _, line -> line.listKey }) { index, line ->
                    val isCurrentMatch = currentMatchLine == index
                    val isSelected = query.isNullOrBlank() &&
                        line.path == document.selectedNodeId && !line.isClosingBrace
                    val rowBg = if (isCurrentMatch || isSelected) NetstatColors.CurrentMatchRow else Color.Transparent

                    // Fixed line-number gutter (does not shift with indentation)
                    CodeRow(
                        gutter = "${index + 1}",
                        modifier = Modifier
                            .background(rowBg)
                            .clickable {
                                document.select(line.path)
                                if (line.isCollapsible) document.toggleCollapsed(line.path)
                            },
                    ) {
                        // Code content: indent only this part, keep the glyph inline
                        Row(modifier = Modifier.padding(start = (line.depth * 14).dp)) {
                            if (line.isCollapsible) {
                                val isCollapsedNow = document.isCollapsed(line.path)
                                Text(
                                    text = if (isCollapsedNow) "▸ " else "▾ ",
                                    style = NetstatType.Code.copy(color = NetstatColors.TextFaint),
                                )
                            }
                            // The only place a line becomes text: this row, while it is on screen.
                            val rendered = remember(line, colors) { line.render(colors) }
                            Text(
                                text = highlightSearch(rendered, query, options),
                                // Syntax-highlight SpanStyles carry per-token color; keep the base color unspecified.
                                style = NetstatType.Code.copy(color = Color.Unspecified),
                            )
                        }
                    }
                }
            }
        }
    }
}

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
            document = rememberJsonDocumentState(),
        )
    }
}
