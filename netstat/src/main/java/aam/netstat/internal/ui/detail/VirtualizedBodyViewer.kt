package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

internal class LineIndex private constructor(
    private val file: File,
    private val byteOffsets: LongArray,
) {
    val lineCount: Int get() = byteOffsets.size

    // Lazily loaded on first search
    private var content: String? = null
    private var charOffsets: IntArray? = null

    fun readLine(index: Int): String {
        if (index < 0 || index >= byteOffsets.size) return ""
        // Use cached content if available
        content?.let { cached ->
            val co = charOffsets!!
            val start = co[index]
            val end = if (index + 1 < co.size) co[index + 1] else cached.length
            return cached.substring(start, end).trimEnd('\n', '\r')
        }
        // Otherwise read from disk
        val start = byteOffsets[index]
        val end = if (index + 1 < byteOffsets.size) byteOffsets[index + 1] else file.length()
        val length = (end - start).toInt().coerceAtMost(10_000)
        val bytes = ByteArray(length)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(bytes, 0, length)
        }
        return String(bytes, Charsets.UTF_8).trimEnd('\n', '\r')
    }

    fun findMatchingLines(query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        ensureContent()
        val lowerContent = content!!.lowercase()
        val lowerQuery = query.lowercase()
        val co = charOffsets!!
        val result = mutableSetOf<Int>()
        var pos = 0
        while (true) {
            val index = lowerContent.indexOf(lowerQuery, pos)
            if (index < 0) break
            result.add(lineForCharOffset(co, index))
            pos = index + lowerQuery.length
        }
        return result.sorted()
    }

    private fun ensureContent() {
        if (content != null) return
        val text = file.readText(Charsets.UTF_8)
        val offsets = mutableListOf(0)
        text.forEachIndexed { i, c ->
            if (c == '\n') offsets.add(i + 1)
        }
        content = text
        charOffsets = offsets.toIntArray()
    }

    companion object {
        fun build(file: File): LineIndex {
            val offsets = mutableListOf(0L)
            file.inputStream().buffered().use { stream ->
                var pos = 0L
                var byte = stream.read()
                while (byte != -1) {
                    pos++
                    if (byte == '\n'.code) offsets.add(pos)
                    byte = stream.read()
                }
            }
            return LineIndex(file, offsets.toLongArray())
        }

        private fun lineForCharOffset(offsets: IntArray, charOffset: Int): Int {
            var low = 0
            var high = offsets.size - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                when {
                    offsets[mid] > charOffset -> high = mid - 1
                    mid + 1 < offsets.size && offsets[mid + 1] <= charOffset -> low = mid + 1
                    else -> return mid
                }
            }
            return low
        }
    }
}

@Composable
internal fun VirtualizedBodyViewer(
    file: File,
    params: RenderParams,
    modifier: Modifier = Modifier,
) {
    val lineIndex = remember(file.absolutePath) { LineIndex.build(file) }
    val lazyListState = rememberLazyListState()

    // Find matching lines on background thread
    val matchingLines by produceState(emptyList(), params.searchQuery, lineIndex) {
        value = if (params.searchQuery.isNullOrEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                lineIndex.findMatchingLines(params.searchQuery)
            }
        }
    }

    var currentMatchIndex by remember { mutableIntStateOf(0) }
    // Reset position when matches change
    LaunchedEffect(matchingLines) { currentMatchIndex = 0 }
    // Scroll to current match
    LaunchedEffect(currentMatchIndex, matchingLines) {
        if (matchingLines.isNotEmpty() && currentMatchIndex in matchingLines.indices) {
            lazyListState.animateScrollToItem(matchingLines[currentMatchIndex])
        }
    }

    val matchSet = remember(matchingLines) { matchingLines.toSet() }

    Column(modifier = modifier.fillMaxSize()) {
        // Search navigation bar
        if (!params.searchQuery.isNullOrEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (matchingLines.isEmpty()) "No results"
                    else "${currentMatchIndex + 1}/${matchingLines.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { currentMatchIndex = (currentMatchIndex - 1) % matchingLines.size },
                    enabled = matchingLines.isNotEmpty(),
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { currentMatchIndex = (currentMatchIndex + 1) % matchingLines.size },
                    enabled = matchingLines.isNotEmpty(),
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next", modifier = Modifier.size(18.dp))
                }
            }
        }

        SelectionContainer {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) },
            ) {
                items(
                    count = lineIndex.lineCount,
                    contentType = { "line" }
                ) { index ->
                    val lineText = remember(file.absolutePath, index) { lineIndex.readLine(index) }
                    val isCurrentMatch = matchingLines.getOrNull(currentMatchIndex) == index
                    val isMatch = index in matchSet

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isCurrentMatch) Modifier.background(Color(0x40FF9800))
                                else if (isMatch) Modifier.background(Color(0x20FFEB3B))
                                else Modifier
                            ),
                    ) {
                        DisableSelection {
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
                        }
                        Text(
                            text = highlightSearch(lineText, params.searchQuery),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}
