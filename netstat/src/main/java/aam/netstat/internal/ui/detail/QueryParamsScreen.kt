package aam.netstat.internal.ui.detail

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatEmptyHint
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.UnsupportedEncodingException
import java.net.URLDecoder

/**
 * One `name=value` pair of the request query, in the order it appears in the URL.
 * [decoded] marks a value that was percent- (or `+`-) encoded in the raw URL, and
 * [occurrence]/[occurrences] position a repeated name ("2 of 2") — both are shown as
 * qualifier chips in design 1t.
 */
internal data class QueryParam(
    val name: String,
    val value: String,
    val decoded: Boolean,
    val occurrence: Int,
    val occurrences: Int,
)

/**
 * Parses the raw query of [url] preserving order and repeats — `Uri.queryParameterNames`
 * is a Set and `Uri.getQueryParameter` keeps only the first value, so both drop
 * `tag=new&tag=sale` down to a single row.
 */
internal fun parseQueryParams(url: String): List<QueryParam> {
    val query = rawQuery(url) ?: return emptyList()
    if (query.isEmpty()) return emptyList()

    val raw = query.split("&").filter { it.isNotEmpty() }.map { pair ->
        val eq = pair.indexOf('=')
        val name = if (eq >= 0) pair.substring(0, eq) else pair
        val value = if (eq >= 0) pair.substring(eq + 1) else ""
        decodeComponent(name) to value
    }
    val totals = raw.groupingBy { it.first }.eachCount()
    val seen = mutableMapOf<String, Int>()
    return raw.map { (name, rawValue) ->
        val value = decodeComponent(rawValue)
        val index = (seen[name] ?: 0) + 1
        seen[name] = index
        QueryParam(
            name = name,
            value = value,
            decoded = value != rawValue,
            occurrence = index,
            occurrences = totals[name] ?: 1,
        )
    }
}

/** The substring between `?` and `#`, or null when the URL carries no query. */
private fun rawQuery(url: String): String? {
    val start = url.indexOf('?')
    if (start < 0) return null
    val fragment = url.indexOf('#', start)
    return url.substring(start + 1, if (fragment < 0) url.length else fragment)
}

private fun decodeComponent(value: String): String = try {
    URLDecoder.decode(value, "UTF-8")
} catch (_: IllegalArgumentException) {
    value
} catch (_: UnsupportedEncodingException) {
    value
}

@Composable
internal fun QueryParamsScreen(
    transactionId: Long,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val request = detail?.request
    val url = request?.url ?: ""
    val params = viewModel.sections.collectAsState().value.queryParams

    QueryParamsContent(
        url = url,
        requestLine = request?.let { "${it.method} ${it.path}" },
        params = params,
        onBack = onBack,
    )
}

@Composable
private fun QueryParamsContent(
    url: String,
    requestLine: String?,
    params: List<QueryParam>,
    onBack: () -> Unit,
) {
    val copy = rememberCopyAction()

    val copyUrl = { copy(url, "URL copied") }
    val copyParams = {
        copy(params.joinToString("\n") { "${it.name}=${it.value}" }, "Parameters copied")
    }

    NetstatDetailScaffold(
        title = "Query parameters",
        subtitle = requestLine,
        onBack = onBack,
        actions = {
            NetstatOverflowAction { dismiss ->
                NetstatMenuItem(
                    text = "Copy full URL",
                    icon = Icons.Default.ContentCopy,
                    enabled = url.isNotEmpty(),
                    onClick = { dismiss(); copyUrl() },
                )
                NetstatMenuItem(
                    text = "Copy parameters",
                    enabled = params.isNotEmpty(),
                    onClick = { dismiss(); copyParams() },
                )
            }
        },
    ) { innerPadding ->
        if (params.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                NetstatEmptyHint(
                    icon = Icons.Outlined.Search,
                    title = "No query parameters",
                    body = "This request carries no query string — everything it sends is in the path, headers or body.",
                )
            }
            return@NetstatDetailScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FullUrlCard(url = url, onCopy = copyUrl)

            NetstatCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                CardSectionHeader(
                    title = "Parameters",
                    count = params.size,
                    trailing = {
                        CopyIconButton(contentDescription = "Copy parameters", onClick = copyParams)
                    },
                )
                params.forEach { param ->
                    CardRowDivider()
                    KeyValueRow(
                        name = param.name,
                        value = param.value,
                        tags = listOfNotNull(paramBadge(param)),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** "1 of 2" for a repeated name, else "decoded" when the raw value was percent-encoded. */
private fun paramBadge(param: QueryParam): String? = when {
    param.occurrences > 1 -> "${param.occurrence} of ${param.occurrences}"
    param.decoded -> "decoded"
    else -> null
}

/** The raw URL with every parameter name tinted inside the string (1t). */
@Composable
private fun FullUrlCard(url: String, onCopy: () -> Unit) {
    val annotated = remember(url) { highlightParamNames(url) }
    NetstatCard(Modifier.fillMaxWidth()) {
        Row {
            Column(Modifier.weight(1f)) {
                Text("FULL URL", style = NetstatType.SectionLabel.copy(letterSpacing = 0.88.sp))
                Spacer(Modifier.height(6.dp))
                Text(annotated, style = NetstatType.Code.copy(lineHeight = 19.sp))
            }
            CopyIconButton(
                contentDescription = "Copy URL",
                onClick = onCopy,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

/** Tints each query-parameter name inside the raw URL string, leaving separators untouched. */
private fun highlightParamNames(url: String): AnnotatedString = buildAnnotatedString {
    val start = url.indexOf('?')
    if (start < 0) {
        append(url)
        return@buildAnnotatedString
    }
    append(url.substring(0, start + 1))
    val fragment = url.indexOf('#', start).let { if (it < 0) url.length else it }
    val query = url.substring(start + 1, fragment)
    val nameStyle = SpanStyle(color = CodeSyntax.Attr, fontWeight = FontWeight.Medium)

    var pos = 0
    while (pos <= query.length) {
        val amp = query.indexOf('&', pos).let { if (it < 0) query.length else it }
        val pair = query.substring(pos, amp)
        val eq = pair.indexOf('=')
        val name = if (eq >= 0) pair.substring(0, eq) else pair
        withStyle(nameStyle) { append(name) }
        append(pair.substring(name.length))
        if (amp >= query.length) break
        append("&")
        pos = amp + 1
    }
    append(url.substring(fragment))
}

// --- Previews ---

private const val PREVIEW_URL =
    "https://api.example.com/api/v2/feed?page=1&limit=20&q=ada%20lovelace&tag=new&tag=sale"

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 812)
@Composable
private fun QueryParamsScreenPreview() {
    NetstatTheme {
        QueryParamsContent(
            url = PREVIEW_URL,
            requestLine = "GET /api/v2/feed",
            params = parseQueryParams(PREVIEW_URL),
            onBack = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 500)
@Composable
private fun QueryParamsEmptyPreview() {
    NetstatTheme {
        QueryParamsContent(
            url = "https://api.example.com/api/v2/feed",
            requestLine = "GET /api/v2/feed",
            params = emptyList(),
            onBack = {},
        )
    }
}
