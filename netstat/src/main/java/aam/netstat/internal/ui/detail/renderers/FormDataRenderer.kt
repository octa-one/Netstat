package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLDecoder

internal class FormDataRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("x-www-form-urlencoded", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        val text = remember(body) { String(body, Charsets.UTF_8) }
        val pairs = remember(text) { parseFormData(text) }

        SelectionContainer {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                pairs.forEach { (key, value) ->
                    Row(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            text = highlightSearch(key, params.searchQuery),
                            style = NetstatType.Value.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                letterSpacing = 0.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.weight(0.4f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = highlightSearch(value, params.searchQuery),
                            style = NetstatType.Value.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                letterSpacing = 0.4.sp,
                                color = Color.Unspecified,
                            ),
                            modifier = Modifier.weight(0.6f),
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun parseFormData(text: String): List<Pair<String, String>> {
    return text.split("&").mapNotNull { pair ->
        val parts = pair.split("=", limit = 2)
        if (parts.size == 2) {
            try {
                URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8")
            } catch (_: Exception) {
                parts[0] to parts[1]
            }
        } else null
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FormDataRendererPreview() {
    NetstatTheme {
        FormDataRenderer().Render(
            body = "name=John+Doe&email=john%40example.com&age=30".toByteArray(),
            params = RenderParams(),
            modifier = Modifier,
        )
    }
}
