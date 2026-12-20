package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.BodyDocuments
import aam.netstat.internal.ui.detail.BodyLoading
import aam.netstat.internal.ui.detail.BodyViewState
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.CodeSurfaceInset
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.detail.hitsByItem
import aam.netstat.internal.ui.detail.hitsOnScreen
import aam.netstat.internal.ui.detail.rememberBodyDocuments
import aam.netstat.internal.ui.detail.rememberBodyViewState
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        XmlBody(body, rememberBodyViewState(params), rememberBodyDocuments(), modifier)
    }
}

/** The document as the view shows it, a line per row. */
internal class XmlLines(body: ByteArray) {
    val lines: List<String> = String(body, Charsets.UTF_8).split('\n').map { it.removeSuffix("\r").take(MAX_XML_LINE_CHARS) }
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
    state: BodyViewState,
    documents: BodyDocuments,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    LaunchedEffect(body) { documents.xml.load(body) { XmlLines(body) } }
    val document = documents.xml.value
    if (document == null) {
        BodyLoading(modifier)
        return
    }
    val lines = document.lines
    val query = state.activeQuery
    val options = state.options

    val listState = rememberLazyListState()
    val hits = documents.search.hitsOnScreen(document, state, listState) { rangesIn ->
        hitsByItem(lines.size) { rangesIn(lines[it]).size }
    }
    val currentLine = hits?.items?.getOrNull(state.currentMatchIndex)

    val styles = xmlStyles()

    CodeSurface(modifier, scrolls = true) {
        SelectionContainer {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = CodeSurfaceInset, bottom = CodeSurfaceInset + bottomInset),
                modifier = Modifier
                    .fillMaxSize()
                    .run { if (state.wrapLines) this else horizontalScroll(rememberScrollState()) },
            ) {
                itemsIndexed(lines) { index, line ->
                    val annotated = remember(line, query, options, styles) {
                        highlightSearch(highlightXml(line, styles), query, options, styles.search)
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
                            softWrap = state.wrapLines,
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

/**
 * The line styles. Compared by value, so that a recomposition does not colour every row again. They are not top-level `val`s because a
 * [SpanStyle] built at class-init time would hold whichever theme was loaded first — see
 * [aam.netstat.internal.ui.theme.NetstatColors].
 */
@Immutable
private data class XmlStyles(
    val punct: SpanStyle,
    val tag: SpanStyle,
    val attr: SpanStyle,
    val string: SpanStyle,
    val comment: SpanStyle,
    val search: Color,
)

@Composable
@ReadOnlyComposable
private fun xmlStyles(): XmlStyles = XmlStyles(
    punct = SpanStyle(color = CodeSyntax.Punct),
    tag = SpanStyle(color = CodeSyntax.Key),
    attr = SpanStyle(color = CodeSyntax.Attr),
    string = SpanStyle(color = CodeSyntax.StringVal),
    comment = SpanStyle(color = NetstatColors.TextFaint, fontStyle = FontStyle.Italic),
    search = NetstatColors.SearchHighlight,
)

/** Colors one XML line. Later passes win, so comments (applied last) grey out everything inside. */
private fun highlightXml(line: String, s: XmlStyles): AnnotatedString = buildAnnotatedString {
    append(line)
    if (line.isEmpty()) return@buildAnnotatedString
    XML_PUNCT.findAll(line).forEach { addStyle(s.punct, it.range.first, it.range.last + 1) }
    XML_TAG.findAll(line).forEach {
        val name = it.groups[1] ?: return@forEach
        addStyle(s.tag, name.range.first, name.range.last + 1)
    }
    XML_ATTR.findAll(line).forEach {
        val name = it.groups[1] ?: return@forEach
        addStyle(s.attr, name.range.first, name.range.last + 1)
    }
    XML_STRING.findAll(line).forEach { addStyle(s.string, it.range.first, it.range.last + 1) }
    XML_COMMENT.findAll(line).forEach { addStyle(s.comment, it.range.first, it.range.last + 1) }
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
            state = rememberBodyViewState(),
            documents = rememberBodyDocuments(),
        )
    }
}
