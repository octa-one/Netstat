package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

internal class HexRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("octet-stream", ignoreCase = true) ||
            contentType.contains("protobuf", ignoreCase = true) ||
            contentType.contains("grpc", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        val lines = remember(body) { buildHexLines(body) }
        SelectionContainer {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .horizontalScroll(rememberScrollState()),
            ) {
                items(lines.size) { index ->
                    Text(
                        text = lines[index],
                        // Design's code role, theme-aware color for the hex dump.
                        style = NetstatType.Code.copy(color = MaterialTheme.colorScheme.onSurface),
                    )
                }
            }
        }
    }
}

private fun buildHexLines(body: ByteArray): List<String> {
    val lines = mutableListOf<String>()
    var offset = 0
    while (offset < body.size) {
        val sb = StringBuilder()
        sb.append("%08X  ".format(offset))
        val end = minOf(offset + 16, body.size)
        for (i in offset until offset + 16) {
            if (i < end) sb.append("%02X ".format(body[i]))
            else sb.append("   ")
            if (i == offset + 7) sb.append(" ")
        }
        sb.append(" |")
        for (i in offset until end) {
            val c = body[i].toInt().toChar()
            sb.append(if (c in ' '..'~') c else '.')
        }
        sb.append("|")
        lines.add(sb.toString())
        offset += 16
    }
    return lines
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun HexRendererPreview() {
    NetstatTheme {
        HexRenderer().Render(
            body = "Hello Netstat! This is a binary body preview.".toByteArray(),
            params = RenderParams(),
            modifier = Modifier,
        )
    }
}
