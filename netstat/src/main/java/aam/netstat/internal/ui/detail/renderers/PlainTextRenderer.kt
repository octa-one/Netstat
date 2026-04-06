package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class PlainTextRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.startsWith("text/", ignoreCase = true) ||
            contentType.contains("form-urlencoded", ignoreCase = true) ||
            contentType.isBlank()
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        val text = remember(body) { String(body, Charsets.UTF_8) }
        SelectionContainer {
            Text(
                text = text,
                fontFamily = CodeFontFamily,
                fontSize = 12.sp,
                modifier = modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) }
                    .padding(16.dp),
            )
        }
    }
}
