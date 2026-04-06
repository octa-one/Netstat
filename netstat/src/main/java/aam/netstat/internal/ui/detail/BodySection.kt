package aam.netstat.internal.ui.detail

import aam.netstat.api.BodyRenderer
import aam.netstat.api.Netstat
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.renderers.FormDataRenderer
import aam.netstat.internal.ui.detail.renderers.HexRenderer
import aam.netstat.internal.ui.detail.renderers.ImageRenderer
import aam.netstat.internal.ui.detail.renderers.JsonRenderer
import aam.netstat.internal.ui.detail.renderers.PlainTextRenderer
import aam.netstat.internal.ui.detail.renderers.XmlRenderer
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

private const val SIZE_THRESHOLD = 1_500_000L // ~1.5MB

private val builtInRenderers: List<BodyRenderer> = listOf(
    JsonRenderer(),
    ImageRenderer(),
    XmlRenderer(),
    FormDataRenderer(),
    HexRenderer(),
    PlainTextRenderer(),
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

    Column(modifier = modifier.fillMaxSize()) {
        // Renderer controls
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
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
                    listOf("JSON", "Image", "XML/HTML", "Plain Text", "Hex", "Form Data").forEach { name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            rendererOverride = name
                            dropdownExpanded = false
                            showRaw = false
                        })
                    }
                }
            }
        }

        val renderParams = RenderParams(lineBreak = lineBreak)

        if (showRaw || bodySize > SIZE_THRESHOLD) {
            // Virtualized plain text for raw view or large bodies
            val file = remember(bodyRef) { getBodyFile(bodyRef) }
            if (file != null) {
                VirtualizedBodyViewer(file = file, params = renderParams)
            } else {
                Text("Body file not found", modifier = Modifier.padding(16.dp))
            }
        } else {
            // Try renderers
            val bytes = remember(bodyRef) { getBodyBytes(bodyRef) }
            if (bytes != null) {
                val ct = contentType ?: ""
                val allRenderers = Netstat.getCustomRenderers() + builtInRenderers
                val renderer = if (rendererOverride != null) {
                    findRendererByName(rendererOverride!!, allRenderers, ct, bytes)
                } else {
                    allRenderers.firstOrNull { it.canRender(ct, bytes) }
                }
                if (renderer != null) {
                    renderer.Render(body = bytes, params = renderParams, modifier = Modifier.fillMaxSize())
                } else {
                    // Fallback to plain text
                    PlainTextRenderer().Render(body = bytes, params = renderParams, modifier = Modifier.fillMaxSize())
                }
            } else {
                Text("Body file not found", modifier = Modifier.padding(16.dp))
            }
        }
    }
}

private fun findRendererByName(name: String, renderers: List<BodyRenderer>, ct: String, bytes: ByteArray): BodyRenderer? {
    return when (name) {
        "JSON" -> renderers.filterIsInstance<JsonRenderer>().firstOrNull()
        "Image" -> renderers.filterIsInstance<ImageRenderer>().firstOrNull()
        "XML/HTML" -> renderers.filterIsInstance<XmlRenderer>().firstOrNull()
        "Plain Text" -> renderers.filterIsInstance<PlainTextRenderer>().firstOrNull()
        "Hex" -> renderers.filterIsInstance<HexRenderer>().firstOrNull()
        "Form Data" -> renderers.filterIsInstance<FormDataRenderer>().firstOrNull()
        else -> renderers.firstOrNull { it.canRender(ct, bytes) }
    }
}
