package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.RandomAccessFile

internal class LineIndex(val offsets: LongArray, val file: File) {
    val lineCount: Int get() = offsets.size

    fun readLine(index: Int): String {
        if (index < 0 || index >= offsets.size) return ""
        val start = offsets[index]
        val end = if (index + 1 < offsets.size) offsets[index + 1] else file.length()
        val length = (end - start).toInt().coerceAtMost(10_000)
        val bytes = ByteArray(length)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(bytes, 0, length)
        }
        return String(bytes, Charsets.UTF_8).trimEnd('\n', '\r')
    }

    companion object {
        fun build(file: File): LineIndex {
            val offsets = mutableListOf(0L)
            file.inputStream().buffered().use { stream ->
                var pos = 0L
                var byte = stream.read()
                while (byte != -1) {
                    pos++
                    if (byte == '\n'.code) {
                        offsets.add(pos)
                    }
                    byte = stream.read()
                }
            }
            return LineIndex(offsets.toLongArray(), file)
        }
    }
}

@Composable
internal fun VirtualizedBodyViewer(
    file: File,
    params: RenderParams,
    modifier: Modifier = Modifier,
    searchMatches: List<Int> = emptyList(),
    currentMatchIndex: Int = -1,
    lazyListState: LazyListState = rememberLazyListState(),
) {
    val lineIndex = remember(file.absolutePath) { LineIndex.build(file) }
    val matchSet = remember(searchMatches) { searchMatches.toSet() }

    SelectionContainer {
        LazyColumn(
            state = lazyListState,
            modifier = modifier
                .fillMaxSize()
                .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) },
        ) {
            items(lineIndex.lineCount) { index ->
                val lineText = remember(file.absolutePath, index) { lineIndex.readLine(index) }
                val isMatch = index in matchSet
                val isCurrentMatch = searchMatches.getOrNull(currentMatchIndex) == index

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isCurrentMatch) Modifier.background(Color(0x40FF9800))
                            else if (isMatch) Modifier.background(Color(0x20FFEB3B))
                            else Modifier
                        ),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(48.dp)
                            .padding(end = 8.dp),
                    )
                    Text(
                        text = lineText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
