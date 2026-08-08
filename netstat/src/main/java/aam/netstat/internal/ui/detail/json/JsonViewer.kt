package aam.netstat.internal.ui.detail.json

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed class ParseResult {
    data object Loading : ParseResult()
    data class Failed(val raw: String) : ParseResult()
    data class Success(val node: JsonNode) : ParseResult()
}

/** Row tint for the current search match / the focused (tapped) line. */
private val CurrentMatchTint = Color(0xFFFFF3D6)

@Composable
internal fun JsonViewer(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
    currentMatchIndex: Int = 0,
    onMatchesChanged: (Int) -> Unit = {},
    onLineSelected: (String) -> Unit = {},
) {
    val isDark = isSystemInDarkTheme()
    val colors = if (isDark) SyntaxColors.Dark else SyntaxColors.Light

    // Parse on a background thread via Moshi's streaming JsonReader
    val parseResult = produceState<ParseResult>(initialValue = ParseResult.Loading, body) {
        value = withContext(Dispatchers.Default) {
            try { ParseResult.Success(JsonNode.parse(body)) }
            catch (_: Exception) { ParseResult.Failed(String(body, Charsets.UTF_8)) }
        }
    }

    when (val result = parseResult.value) {
        is ParseResult.Loading -> {
            Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        is ParseResult.Failed -> {
            CodeSurface(modifier) {
                SelectionContainer {
                    Text(
                        text = highlightSearch(result.raw, params.searchQuery),
                        style = NetstatType.Code,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            return
        }
        is ParseResult.Success -> { /* continue below */ }
    }

    val node = (parseResult.value as ParseResult.Success).node

    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    val collapsedSet = remember(collapsed.toMap()) { collapsed.filter { it.value }.keys }

    // Flatten on a background thread
    val linesState = produceState(initialValue = emptyList<JsonLine>(), node, collapsedSet, isDark) {
        value = withContext(Dispatchers.Default) { flattenJson(node, collapsedSet, colors) }
    }
    val lines = linesState.value

    if (lines.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var selectedNodeId by remember { mutableStateOf<String?>(null) }
    val lazyListState = rememberLazyListState()

    // Search: indices of lines whose text contains the query (case-insensitive).
    val query = params.searchQuery
    val matchingLines = remember(lines, query) {
        if (query.isNullOrBlank()) emptyList()
        else lines.mapIndexedNotNull { i, line -> if (line.text.text.contains(query, ignoreCase = true)) i else null }
    }

    LaunchedEffect(matchingLines) { onMatchesChanged(matchingLines.size) }

    // Default the breadcrumb to the root path until a line is tapped.
    LaunchedEffect(lines) {
        if (selectedNodeId == null) onLineSelected(lines.first().path)
    }

    // Scroll to the current match
    LaunchedEffect(currentMatchIndex, matchingLines) {
        if (matchingLines.isNotEmpty() && currentMatchIndex in matchingLines.indices) {
            lazyListState.animateScrollToItem(matchingLines[currentMatchIndex])
        }
    }

    val currentMatchLine = matchingLines.getOrNull(currentMatchIndex)

    CodeSurface(modifier) {
        SelectionContainer {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) },
            ) {
                itemsIndexed(lines, key = { _, line -> line.nodeId + line.depth }) { index, line ->
                    val isCurrentMatch = currentMatchLine == index
                    val isSelected = query.isNullOrBlank() && line.nodeId == selectedNodeId
                    val rowBg = if (isCurrentMatch || isSelected) CurrentMatchTint else Color.Transparent

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                            .clickable {
                                selectedNodeId = line.nodeId
                                onLineSelected(line.path)
                                if (line.isCollapsible) {
                                    collapsed[line.nodeId] = !(collapsed[line.nodeId] ?: false)
                                }
                            },
                    ) {
                        // Fixed line-number gutter (does not shift with indentation)
                        DisableSelection {
                            Text(
                                text = "${index + 1}",
                                // LineNumber preset omits lineHeight; keep 24.sp so gutter aligns with the code rows.
                                style = NetstatType.LineNumber.copy(lineHeight = 24.sp),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(34.dp).padding(end = 12.dp),
                            )
                        }
                        // Code content: indent only this part, keep the glyph inline
                        Row(modifier = Modifier.padding(start = (line.depth * 14).dp)) {
                            if (line.isCollapsible) {
                                val isCollapsedNow = collapsed[line.nodeId] ?: false
                                Text(
                                    text = if (isCollapsedNow) "▸ " else "▾ ",
                                    style = NetstatType.Code.copy(color = NetstatColors.TextFaint),
                                )
                            }
                            Text(
                                text = highlightSearch(line.text, query),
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

/** #FBFBFE code surface with a 1px top divider and 10dp of vertical padding (design 1e/1f). */
@Composable
private fun CodeSurface(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Box(Modifier.fillMaxSize().padding(vertical = 10.dp)) {
            content()
        }
    }
}

// --- Previews ---
// Note: the parse runs in produceState, so the static preview shows the loading state;
// use interactive mode to see the rendered tree.

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 400)
@Composable
private fun JsonViewerPreview() {
    NetstatTheme {
        JsonViewer(
            body = """{"id":1,"name":"John","tags":["a","b"],"address":{"city":"Berlin","zip":"10115"}}""".toByteArray(),
            params = RenderParams(),
        )
    }
}
