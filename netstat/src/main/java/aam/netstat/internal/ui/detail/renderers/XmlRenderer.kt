package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class XmlRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("xml", ignoreCase = true) ||
            contentType.contains("html", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        val text = remember(body) { String(body, Charsets.UTF_8) }
        val isDark = isSystemInDarkTheme()
        val annotated = remember(text, isDark) { highlightXml(text, isDark) }
        val highlighted = remember(annotated, params.searchQuery) { highlightSearch(annotated, params.searchQuery) }

        SelectionContainer {
            Text(
                text = highlighted,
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

private val TAG_REGEX = Regex("</?[a-zA-Z][a-zA-Z0-9:._-]*")
private val ATTR_REGEX = Regex("\\s([a-zA-Z][a-zA-Z0-9:._-]*)\\s*=")
private val STRING_REGEX = Regex("\"[^\"]*\"|'[^']*'")

private fun highlightXml(text: String, isDark: Boolean) = buildAnnotatedString {
    val tagColor = if (isDark) Color(0xFF90CAF9) else Color(0xFF0000CC)
    val attrColor = if (isDark) Color(0xFFCE93D8) else Color(0xFF9876AA)
    val stringColor = if (isDark) Color(0xFFA5D6A7) else Color(0xFF6A8759)

    append(text)

    TAG_REGEX.findAll(text).forEach { match ->
        addStyle(SpanStyle(color = tagColor), match.range.first, match.range.last + 1)
    }
    ATTR_REGEX.findAll(text).forEach { match ->
        val group = match.groups[1] ?: return@forEach
        addStyle(SpanStyle(color = attrColor), group.range.first, group.range.last + 1)
    }
    STRING_REGEX.findAll(text).forEach { match ->
        addStyle(SpanStyle(color = stringColor), match.range.first, match.range.last + 1)
    }
}
