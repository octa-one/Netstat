package aam.netstat.internal.ui.detail

import aam.netstat.api.BodyRenderer
import aam.netstat.api.Netstat
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.renderers.FormDataRenderer
import aam.netstat.internal.ui.detail.renderers.HexRenderer
import aam.netstat.internal.ui.detail.renderers.ImageRenderer
import aam.netstat.internal.ui.detail.renderers.JsonRenderer
import aam.netstat.internal.ui.detail.renderers.XmlRenderer
import androidx.compose.animation.animateBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import java.io.File

private const val SIZE_THRESHOLD = 1_500_000L // ~1.5MB

private val builtInRenderers: List<BodyRenderer> = listOf(
    JsonRenderer(),
    ImageRenderer(),
    XmlRenderer(),
    FormDataRenderer(),
    HexRenderer(),
)

@Composable
internal fun BodySection(
    bodyRef: String?,
    contentType: String?,
    bodySize: Long,
    getBodyFile: (String) -> File?,
    getBodyBytes: (String) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    if (bodyRef == null) {
        Text(
            text = "No body",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(16.dp),
        )
        return
    }

    var lineBreak by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    var rendererOverride by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchCount by remember { mutableIntStateOf(0) }
    var currentMatchIndex by remember { mutableIntStateOf(0) }

    val focusRequester = remember { FocusRequester() }

    Column(modifier = modifier.fillMaxSize()) {
        // Renderer controls
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = lineBreak,
                onClick = { lineBreak = !lineBreak },
                label = { Text("Break") },
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = showRaw,
                onClick = {
                    showRaw = !showRaw
                },
                label = { Text("Raw") },
            )
            Spacer(Modifier.width(8.dp))
            // Renderer override dropdown
            var dropdownExpanded by remember { mutableStateOf(false) }
            Box {
                FilterChip(
                    selected = !showRaw,
                    onClick = { dropdownExpanded = true },
                    label = { Text(rendererOverride ?: "Auto") },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null
                        )
                    }
                )
                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    DropdownMenuItem(text = { Text("Auto") }, onClick = {
                        rendererOverride = null
                        dropdownExpanded = false
                        showRaw = false
                    })
                    listOf("JSON", "Image", "XML/HTML", "Hex", "Form Data").forEach { name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            rendererOverride = name
                            dropdownExpanded = false
                            showRaw = false
                        })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            FilterChip(
                selected = showSearch,
                onClick = {
                    showSearch = !showSearch
                    if (showSearch) {
                        focusRequester.requestFocus()
                    } else {
                        searchQuery = ""
                    }
                },
                label = { Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(18.dp)) },
            )
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    currentMatchIndex = 0
                },
                placeholder = { Text("Search body...") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (searchQuery.isNotEmpty()) {
                            Text(
                                text = if (matchCount == 0) "0" else "${currentMatchIndex + 1}/$matchCount",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            IconButton(
                                onClick = { currentMatchIndex = (currentMatchIndex - 1).mod(matchCount) },
                                enabled = matchCount > 0,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { currentMatchIndex = (currentMatchIndex + 1) % matchCount },
                                enabled = matchCount > 0,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    matchCount = 0
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .focusRequester(focusRequester),
                shape = RoundedCornerShape(8.dp)
            )
        }

        val renderParams = RenderParams(
            lineBreak = lineBreak,
            searchQuery = searchQuery.ifEmpty { null },
        )

        val file = remember(bodyRef) { getBodyFile(bodyRef) }

        // Only load bytes for small bodies — renderers operate on in-memory bytes,
        // while large bodies fall through to VirtualizedBodyViewer which reads from file.
        val bytes = remember(bodyRef) {
            if (bodySize <= SIZE_THRESHOLD) getBodyBytes(bodyRef) else null
        }

        // Find matching renderer (unless raw mode or large body)
        val renderer = if (!showRaw && bytes != null) {
            val ct = contentType ?: ""
            val allRenderers = Netstat.getCustomRenderers() + builtInRenderers
            if (rendererOverride != null) {
                findRendererByName(rendererOverride!!, allRenderers, ct, bytes)
            } else {
                allRenderers.firstOrNull { it.canRender(ct, bytes) }
            }
        } else {
            null
        }

        if (renderer != null) {
            renderer.Render(body = bytes!!, params = renderParams, modifier = Modifier.fillMaxSize())
        } else if (file != null) {
            VirtualizedBodyViewer(
                file = file,
                params = renderParams,
                currentMatchIndex = currentMatchIndex,
                onMatchesChanged = { count ->
                    matchCount = count
                    if (currentMatchIndex >= count) currentMatchIndex = 0
                },
            )
        } else {
            Text("Body file not found", modifier = Modifier.padding(16.dp))
        }
    }
}

private fun findRendererByName(name: String, renderers: List<BodyRenderer>, ct: String, bytes: ByteArray): BodyRenderer? {
    return when (name) {
        "JSON" -> renderers.filterIsInstance<JsonRenderer>().firstOrNull()
        "Image" -> renderers.filterIsInstance<ImageRenderer>().firstOrNull()
        "XML/HTML" -> renderers.filterIsInstance<XmlRenderer>().firstOrNull()
        "Hex" -> renderers.filterIsInstance<HexRenderer>().firstOrNull()
        "Form Data" -> renderers.filterIsInstance<FormDataRenderer>().firstOrNull()
        else -> renderers.firstOrNull { it.canRender(ct, bytes) }
    }
}
