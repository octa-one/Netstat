package aam.netstat.internal.ui.detail.json

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
internal fun JsonViewer(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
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
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        is ParseResult.Failed -> {
            SelectionContainer {
                Text(
                    text = result.raw,
                    fontFamily = CodeFontFamily,
                    fontSize = 12.sp,
                    modifier = modifier.padding(16.dp),
                )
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
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    SelectionContainer {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) },
        ) {
            itemsIndexed(lines, key = { _, line -> line.nodeId + line.depth }) { index, line ->
                Row(
                    modifier = Modifier
                        .then(
                            if (line.isCollapsible) Modifier.clickable {
                                val current = collapsed[line.nodeId] ?: false
                                collapsed[line.nodeId] = !current
                            } else Modifier
                        )
                        .padding(start = (line.depth * 16).dp),
                ) {
                    // Line number
                    DisableSelection {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .width(40.dp)
                                .padding(end = 8.dp),
                        )
                    }
                    // Collapse indicator
                    if (line.isCollapsible) {
                        val isCollapsed = collapsed[line.nodeId] ?: false
                        Text(
                            text = if (isCollapsed) "\u25B6 " else "\u25BC ",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = highlightSearch(line.text, params.searchQuery),
                        fontFamily = CodeFontFamily,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
