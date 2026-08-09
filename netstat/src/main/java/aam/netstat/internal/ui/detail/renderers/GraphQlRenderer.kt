package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.detail.BodySearchOptions
import aam.netstat.internal.ui.detail.CodeRow
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.EmptyBodyState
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
import androidx.compose.foundation.layout.fillMaxWidth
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
        GraphQlBody(body = body, params = params, modifier = modifier)
    }
}

@Composable
internal fun GraphQlBody(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
    options: BodySearchOptions = BodySearchOptions(),
    currentMatchIndex: Int = 0,
    onMatchesChanged: (Int) -> Unit = {},
    bottomInset: Dp = 0.dp,
) {
    val request = remember(body) {
        runCatching { GraphQlParser.parseRequest("application/json", body) }.getOrNull()
    }
    val document = request?.document

    if (document == null) {
        // A persisted query sends a hash instead of the document. There is genuinely nothing to
        // render, and saying so beats an empty code surface that looks like a capture failure.
        EmptyBodyState(
            title = "No document sent",
            modifier = modifier,
            message = if (request?.persisted == true) {
                "The client sent a persisted-query hash, so the operation text never went over the " +
                    "wire. Raw shows the envelope that did."
            } else {
                "This body has no GraphQL document. Raw shows what was captured."
            },
        )
        return
    }

    val lines = remember(document) { document.split('\n').map { it.removeSuffix("\r") } }
    val variables = request.variables
    val query = params.searchQuery

    // One entry per occurrence — the counter reads hits, not matching lines. Variables are part of
    // the view, so they are part of what search counts.
    val matchLines = remember(lines, variables, query, options) {
        if (query.isNullOrBlank()) {
            emptyList()
        } else {
            buildList {
                lines.forEachIndexed { i, line -> repeat(searchCount(line, query, options)) { add(i) } }
                variables.forEachIndexed { i, (name, value) ->
                    repeat(searchCount("$name $value", query, options)) { add(lines.size + i) }
                }
            }
        }
    }
    LaunchedEffect(matchLines) { onMatchesChanged(matchLines.size) }

    val currentLine = matchLines.getOrNull(currentMatchIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(currentMatchIndex, matchLines) { currentLine?.let { listState.animateScrollToItem(it) } }

    val copy = rememberCopyAction()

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
                        highlightSearch(highlightGraphQl(line), query, options)
                    }
                    CodeRow(
                        gutter = "${index + 1}",
                        modifier = if (index == currentLine) {
                            Modifier.background(NetstatColors.CurrentMatchRow)
                        } else {
                            Modifier
                        },
                    ) {
                        Text(text = annotated, style = NetstatType.Code, softWrap = params.lineBreak)
                    }
                }

                if (variables.isNotEmpty()) {
                    item {
                        CardRowDivider()
                        CardSectionHeader(
                            title = "Variables",
                            count = variables.size,
                            trailing = {
                                CopyIconButton(
                                    contentDescription = "Copy variables",
                                    onClick = {
                                        copy(
                                            variables.joinToString("\n") { (n, v) -> "$n: $v" },
                                            "Variables copied",
                                        )
                                    },
                                )
                            },
                        )
                    }
                    itemsIndexed(variables) { index, (name, value) ->
                        CardRowDivider()
                        KeyValueRow(
                            name = name,
                            value = value,
                            modifier = if (lines.size + index == currentLine) {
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

private val PunctStyle = SpanStyle(color = CodeSyntax.Punct)
private val FieldStyle = SpanStyle(color = CodeSyntax.StringVal)
private val TypeStyle = SpanStyle(color = CodeSyntax.Key)
private val VariableStyle = SpanStyle(color = CodeSyntax.Number)
private val KeywordStyle = SpanStyle(color = CodeSyntax.Bool)
private val NameStyle = SpanStyle(color = NetstatColors.TextPrimary, fontWeight = FontWeight.Bold)

/**
 * Colours one line of a GraphQL document (design 3g's palette). Passes run broad to specific and
 * later ones win: every identifier starts out a field, then argument types, variables, keywords and
 * finally the operation name take their spans back.
 */
private fun highlightGraphQl(line: String): AnnotatedString = buildAnnotatedString {
    append(line)
    if (line.isEmpty()) return@buildAnnotatedString
    val comment = line.indexOf('#')
    if (comment == 0) {
        addStyle(SpanStyle(color = NetstatColors.TextFaint), 0, line.length)
        return@buildAnnotatedString
    }
    GQL_PUNCT.findAll(line).forEach { addStyle(PunctStyle, it.range.first, it.range.last + 1) }
    GQL_IDENT.findAll(line).forEach {
        if (it.value !in GQL_KEYWORDS) addStyle(FieldStyle, it.range.first, it.range.last + 1)
    }
    GQL_TYPE.findAll(line).forEach {
        val type = it.groups[1] ?: return@forEach
        addStyle(TypeStyle, type.range.first, type.range.last + 1)
    }
    GQL_VARIABLE.findAll(line).forEach { addStyle(VariableStyle, it.range.first, it.range.last + 1) }
    GQL_STRING.findAll(line).forEach { addStyle(FieldStyle, it.range.first, it.range.last + 1) }
    GQL_IDENT.findAll(line).forEach {
        if (it.value in GQL_KEYWORDS) addStyle(KeywordStyle, it.range.first, it.range.last + 1)
    }
    GQL_OPERATION.findAll(line).forEach {
        val name = it.groups[2] ?: return@forEach
        addStyle(NameStyle, name.range.first, name.range.last + 1)
    }
    if (comment > 0) addStyle(SpanStyle(color = NetstatColors.TextFaint), comment, line.length)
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
        GraphQlBody(body = body.toByteArray(), params = RenderParams())
    }
}
