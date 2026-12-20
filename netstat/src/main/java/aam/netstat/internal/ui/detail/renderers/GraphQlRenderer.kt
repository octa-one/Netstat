package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.ui.common.CardHeaderDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.NetstatDivider
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.detail.BodyDocuments
import aam.netstat.internal.ui.detail.BodyLoading
import aam.netstat.internal.ui.detail.BodyViewState
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.CodeSurfaceInset
import aam.netstat.internal.ui.detail.EmptyBodyState
import aam.netstat.internal.ui.detail.UnreadableBodyState
import aam.netstat.internal.ui.detail.clipped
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The label design 3g gives this view, ahead of Raw and Hex. */
internal const val GRAPHQL_LABEL = "GraphQL"

/**
 * Design 3g — a GraphQL request rendered as what it is: the document, syntax-highlighted with the
 * usual line-number gutter, and its variables listed beneath.
 *
 * It claims only *request* envelopes. A GraphQL response is `{"data":…,"errors":…}` — ordinary
 * JSON, which the JSON tree already renders better than a text view would.
 */
internal class GraphQlRenderer : BodyRenderer {
    override val supportsWrap: Boolean = true

    override fun canRender(contentType: String, body: ByteArray): Boolean {
        if (body.isEmpty() || body.size > GraphQlParser.MAX_INSPECT_BYTES) return false
        val type = contentType.lowercase()
        if (!type.contains("json") && !type.contains("graphql")) return false
        return runCatching { GraphQlParser.parseRequest(contentType, body) }.getOrNull() != null
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        GraphQlBody(body, rememberBodyViewState(params), rememberBodyDocuments(), modifier)
    }
}

/** The request as the view shows it. [lines] is null when there is no document in it. */
internal class GraphQlDocument(body: ByteArray) {
    private val request = runCatching { GraphQlParser.parseRequest("application/json", body) }.getOrNull()
    val persisted: Boolean = request?.persisted == true
    val lines: List<String>? = request?.document?.split('\n')?.map { it.removeSuffix("\r").clipped() }
    val variables = request?.variables.orEmpty()
}

@Composable
internal fun GraphQlBody(
    body: ByteArray,
    state: BodyViewState,
    documents: BodyDocuments,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    LaunchedEffect(body) { documents.graphQl.load(body) { GraphQlDocument(body) } }
    val document = documents.graphQl.value
    if (document == null) {
        BodyLoading(modifier)
        return
    }

    val lines = document.lines
    if (lines == null) {
        if (document.persisted) {
            // It sends a hash instead of the document, so there is genuinely nothing to render, and
            // saying so beats an empty code surface that looks like a capture failure.
            EmptyBodyState(
                title = "No document sent",
                modifier = modifier,
                message = "The client sent a persisted-query hash, so the operation text never went over the " +
                    "wire. Raw shows the envelope that did.",
            )
        } else {
            UnreadableBodyState(GRAPHQL_LABEL, modifier)
        }
        return
    }

    val variables = document.variables
    val query = state.activeQuery
    val options = state.options

    val listState = rememberLazyListState()
    // Variables are part of the view, so they are part of what search counts. The first of them comes
    // after their header.
    val firstVariable = lines.size + 1
    val hits = documents.search.hitsOnScreen(document, state, listState) { rangesIn ->
        hitsByItem(firstVariable + variables.size) { item ->
            when {
                item < lines.size -> rangesIn(lines[item]).size
                item < firstVariable -> 0
                else -> variables[item - firstVariable].let { (name, value) -> rangesIn("$name $value").size }
            }
        }
    }
    val currentItem = hits?.items?.getOrNull(state.currentMatchIndex)

    val copy = rememberCopyAction()

    val styles = gqlStyles()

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
                        highlightSearch(highlightGraphQl(line, styles), query, options, styles.search)
                    }
                    CodeRow(
                        gutter = "${index + 1}",
                        modifier = if (index == currentItem) {
                            Modifier.background(NetstatColors.CurrentMatchRow)
                        } else {
                            Modifier
                        },
                    ) {
                        Text(text = annotated, style = NetstatType.Code, softWrap = state.wrapLines)
                    }
                }

                if (variables.isNotEmpty()) {
                    item {
                        // The query ends as far from the rule as it starts from the one above it.
                        Spacer(Modifier.height(CodeSurfaceInset))
                        // Above a header, not between rows: the query ends here and a new section
                        // starts, so the rule runs edge to edge.
                        CardHeaderDivider()
                        CardSectionHeader(
                            title = "Variables",
                            count = variables.size,
                            action = {
                                CopyIconButton(
                                    contentDescription = "Copy variables",
                                    onClick = {
                                        copy(variables.joinToString("\n") { (n, v) -> "$n: $v" })
                                    },
                                )
                            },
                        )
                    }
                    itemsIndexed(variables) { index, (name, value) ->
                        if (index == 0) CardHeaderDivider() else NetstatDivider()
                        KeyValueRow(
                            name = name,
                            value = value.clipped(),
                            modifier = if (firstVariable + index == currentItem) {
                                Modifier.fillMaxWidth().background(NetstatColors.CurrentMatchRow)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
    }
}

private val GQL_KEYWORDS = setOf("query", "mutation", "subscription", "fragment", "on", "true", "false", "null")

private val GQL_PUNCT = Regex("[{}()\\[\\],:!@|=]")
private val GQL_IDENT = Regex("[_A-Za-z][_0-9A-Za-z]*")
private val GQL_VARIABLE = Regex("\\$[_A-Za-z][_0-9A-Za-z]*")
private val GQL_TYPE = Regex(":\\s*(\\[?[_A-Za-z][_0-9A-Za-z]*!?]?!?)")
private val GQL_STRING = Regex("\"\"\".*?\"\"\"|\"[^\"]*\"")
private val GQL_OPERATION = Regex("\\b(query|mutation|subscription|fragment)\\s+([_A-Za-z][_0-9A-Za-z]*)")

/**
 * The line styles, compared by value and not made at class-init time — a top-level
 * [SpanStyle] would freeze in whichever theme happened to load first.
 */
@Immutable
private data class GqlStyles(
    val punct: SpanStyle,
    val field: SpanStyle,
    val type: SpanStyle,
    val variable: SpanStyle,
    val keyword: SpanStyle,
    val name: SpanStyle,
    val comment: SpanStyle,
    val search: Color,
)

@Composable
@ReadOnlyComposable
private fun gqlStyles(): GqlStyles = GqlStyles(
    punct = SpanStyle(color = CodeSyntax.Punct),
    field = SpanStyle(color = CodeSyntax.StringVal),
    type = SpanStyle(color = CodeSyntax.Key),
    variable = SpanStyle(color = CodeSyntax.Number),
    keyword = SpanStyle(color = CodeSyntax.Bool),
    name = SpanStyle(color = NetstatColors.TextPrimary, fontWeight = FontWeight.Bold),
    comment = SpanStyle(color = NetstatColors.TextFaint),
    search = NetstatColors.SearchHighlight,
)

/**
 * Colours one line of a GraphQL document (design 3g's palette). Passes run broad to specific and
 * later ones win: every identifier starts out a field, then argument types, variables, keywords and
 * finally the operation name take their spans back.
 */
private fun highlightGraphQl(line: String, s: GqlStyles): AnnotatedString = buildAnnotatedString {
    append(line)
    if (line.isEmpty()) return@buildAnnotatedString
    val comment = line.indexOf('#')
    if (comment == 0) {
        addStyle(s.comment, 0, line.length)
        return@buildAnnotatedString
    }
    GQL_PUNCT.findAll(line).forEach { addStyle(s.punct, it.range.first, it.range.last + 1) }
    GQL_IDENT.findAll(line).forEach {
        if (it.value !in GQL_KEYWORDS) addStyle(s.field, it.range.first, it.range.last + 1)
    }
    GQL_TYPE.findAll(line).forEach {
        val type = it.groups[1] ?: return@forEach
        addStyle(s.type, type.range.first, type.range.last + 1)
    }
    GQL_VARIABLE.findAll(line).forEach { addStyle(s.variable, it.range.first, it.range.last + 1) }
    GQL_STRING.findAll(line).forEach { addStyle(s.field, it.range.first, it.range.last + 1) }
    GQL_IDENT.findAll(line).forEach {
        if (it.value in GQL_KEYWORDS) addStyle(s.keyword, it.range.first, it.range.last + 1)
    }
    GQL_OPERATION.findAll(line).forEach {
        val name = it.groups[2] ?: return@forEach
        addStyle(s.name, name.range.first, name.range.last + 1)
    }
    if (comment > 0) addStyle(s.comment, comment, line.length)
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun GraphQlRendererPreview() {
    val body = """
        {"operationName":"FeedItems",
         "query":"query FeedItems(${'$'}page: Int!, ${'$'}limit: Int!) {\n  feed(page: ${'$'}page, limit: ${'$'}limit) {\n    items {\n      id\n      title\n      author { name }\n    }\n    pageInfo { hasNextPage }\n  }\n}",
         "variables":{"page":1,"limit":20,"includeDrafts":false}}
    """.trimIndent()
    NetstatTheme {
        GraphQlBody(body.toByteArray(), rememberBodyViewState(), rememberBodyDocuments())
    }
}
