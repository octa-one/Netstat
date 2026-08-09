package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.BodySearchOptions
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.detail.searchCount
import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Guard against pathological single-token XML — the renderer is a highlighter, not a parser. */
private const val MAX_XML_LINE_CHARS = 4_000

internal class XmlRenderer : BodyRenderer {
    override val supportsWrap: Boolean = true

    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("xml", ignoreCase = true) ||
            contentType.contains("html", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        XmlBody(body = body, params = params, modifier = modifier)
    }
}

/**
 * Design 2e — "same anatomy as JSON": the 34dp line-number gutter, the shared code surface, and
 * the JSON syntax palette (tags [CodeSyntax.Key], attributes [CodeSyntax.Attr], strings
 * [CodeSyntax.StringVal], punctuation [CodeSyntax.Punct], comments faint italic). Lines are
 * highlighted lazily per row, so a large document doesn't build one giant AnnotatedString.
 */
@Composable
internal fun XmlBody(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
    options: BodySearchOptions = BodySearchOptions(),
    currentMatchIndex: Int = 0,
    onMatchesChanged: (Int) -> Unit = {},
    bottomInset: Dp = 0.dp,
) {
    val lines = remember(body) {
        String(body, Charsets.UTF_8).split('\n').map { line ->
            val trimmed = line.removeSuffix("\r")
            if (trimmed.length > MAX_XML_LINE_CHARS) trimmed.take(MAX_XML_LINE_CHARS) else trimmed
        }
    }
    val query = params.searchQuery

    // One entry per occurrence — the counter reads hits, not matching lines.
    val matchLines = remember(lines, query, options) {
        if (query.isNullOrBlank()) {
            emptyList()
        } else {
            buildList {
                lines.forEachIndexed { i, line -> repeat(searchCount(line, query, options)) { add(i) } }
            }
        }
    }
    LaunchedEffect(matchLines) { onMatchesChanged(matchLines.size) }

    val currentLine = matchLines.getOrNull(currentMatchIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(currentMatchIndex, matchLines) { currentLine?.let { listState.animateScrollToItem(it) } }

    CodeSurface(modifier) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = bottomInset),
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (params.lineBreak) this else horizontalScroll(rememberScrollState()) },
            ) {
                itemsIndexed(lines) { index, line ->
                    val annotated = remember(line, query, options) {
                        highlightSearch(highlightXml(line), query, options)
                    }
                    CodeRow(
                        gutter = "${index + 1}",
                        modifier = if (index == currentLine) {
                            Modifier.background(NetstatColors.CurrentMatchRow)
                        } else {
                            Modifier
                        },
                    ) {
                        Text(
                            text = annotated,
                            // Syntax spans carry the token colors; text nodes keep the code default.
                            style = NetstatType.Code,
                            softWrap = params.lineBreak,
                        )
                    }
                }
            }
        }
    }
}

private val XML_PUNCT = Regex("</|/>|\\?>|<\\?|[<>=]")
private val XML_TAG = Regex("(?:</|<\\?|<)([A-Za-z_][A-Za-z0-9:._-]*)")
private val XML_ATTR = Regex("\\s([A-Za-z_][A-Za-z0-9:._-]*)\\s*=")
private val XML_STRING = Regex("\"[^\"]*\"|'[^']*'")
private val XML_COMMENT = Regex("<!--.*?-->|<!--.*|.*-->")

private val PunctStyle = SpanStyle(color = CodeSyntax.Punct)
private val TagStyle = SpanStyle(color = CodeSyntax.Key)
private val AttrStyle = SpanStyle(color = CodeSyntax.Attr)
private val StringStyle = SpanStyle(color = CodeSyntax.StringVal)
private val CommentStyle = SpanStyle(color = NetstatColors.TextFaint, fontStyle = FontStyle.Italic)

/** Colors one XML line. Later passes win, so comments (applied last) grey out everything inside. */
private fun highlightXml(line: String): AnnotatedString = buildAnnotatedString {
    append(line)
    if (line.isEmpty()) return@buildAnnotatedString
    XML_PUNCT.findAll(line).forEach { addStyle(PunctStyle, it.range.first, it.range.last + 1) }
    XML_TAG.findAll(line).forEach {
        val name = it.groups[1] ?: return@forEach
        addStyle(TagStyle, name.range.first, name.range.last + 1)
    }
    XML_ATTR.findAll(line).forEach {
        val name = it.groups[1] ?: return@forEach
        addStyle(AttrStyle, name.range.first, name.range.last + 1)
    }
    XML_STRING.findAll(line).forEach { addStyle(StringStyle, it.range.first, it.range.last + 1) }
    XML_COMMENT.findAll(line).forEach { addStyle(CommentStyle, it.range.first, it.range.last + 1) }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 260)
@Composable
private fun XmlRendererPreview() {
    NetstatTheme {
        XmlBody(
            body = (
                "<?xml version=\"1.0\"?>\n" +
                    "<feed page=\"1\">\n" +
                    "  <user id=\"8842\">\n" +
                    "    <name>Ada Lovelace</name>\n" +
                    "    <email>ada@example.com</email>\n" +
                    "  </user>\n" +
                    "  <!-- 2 more users -->\n" +
                    "</feed>"
                ).toByteArray(),
            params = RenderParams(),
        )
    }
}
