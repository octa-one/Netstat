package aam.netstat.internal.ui.detail.json

import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun JsonViewer(
    json: String,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val colors = if (isDark) SyntaxColors.Dark else SyntaxColors.Light
    val node = remember(json) {
        try { JsonNode.parse(json) }
        catch (_: Exception) { null }
    }

    if (node == null) {
        SelectionContainer {
            Text(
                text = json,
                fontFamily = CodeFontFamily,
                fontSize = 12.sp,
                modifier = modifier.padding(16.dp),
            )
        }
        return
    }

    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    val collapsedSet = remember(collapsed.toMap()) { collapsed.filter { it.value }.keys }
    val lines = remember(node, collapsedSet, isDark) { flattenJson(node, collapsedSet, colors) }
    SelectionContainer {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState()),
        ) {
            items(lines, key = { it.nodeId + it.depth }) { line ->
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
                    Text(
                        text = "${lines.indexOf(line) + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(40.dp)
                            .padding(end = 8.dp),
                    )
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
                        text = line.text,
                        fontFamily = CodeFontFamily,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
