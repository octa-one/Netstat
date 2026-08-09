package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.REDACTION_SENTINEL
import aam.netstat.internal.ui.detail.BodySearchOptions
import aam.netstat.internal.ui.detail.searchCount
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.net.URLDecoder

/**
 * One parsed `application/x-www-form-urlencoded` field. [decoded] drives the design's "decoded"
 * qualifier chip — it is only shown when percent/plus decoding actually changed the value.
 */
internal class FormField(
    val key: String,
    val value: String,
    val decoded: Boolean,
    val redacted: Boolean,
)

internal class FormDataRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("x-www-form-urlencoded", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        FormDataBody(body = body, params = params, modifier = modifier)
    }
}

/**
 * Design 2d: one field per row, hairline-separated. Deliberate deviation from the chunk's stacked
 * key-over-value pairs — a form field is a key and a value like a query parameter, a cookie or a
 * header, so it uses the same single-line [KeyValueRow] they all do. Search tints the row holding
 * the current hit (the rows render plain strings).
 */
@Composable
internal fun FormDataBody(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
    options: BodySearchOptions = BodySearchOptions(),
    currentMatchIndex: Int = 0,
    onMatchesChanged: (Int) -> Unit = {},
    bottomInset: Dp = 0.dp,
) {
    val fields = remember(body) { parseFormData(String(body, Charsets.UTF_8)) }
    val query = params.searchQuery

    // One entry per occurrence (row index repeated), so the counter reads hits, not rows.
    val matchRows = remember(fields, query, options) {
        if (query.isNullOrBlank()) {
            emptyList()
        } else {
            buildList {
                fields.forEachIndexed { i, field ->
                    val hits = searchCount(field.key, query, options) +
                        if (field.redacted) 0 else searchCount(field.value, query, options)
                    repeat(hits) { add(i) }
                }
            }
        }
    }
    LaunchedEffect(matchRows) { onMatchesChanged(matchRows.size) }

    val currentRow = matchRows.getOrNull(currentMatchIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(currentRow) { currentRow?.let { listState.animateScrollToItem(it) } }

    // Own the code surface: the design's rows carry their own hairlines, so unlike the code views
    // there is no 10dp inset between the card chrome and the first row.
    SelectionContainer {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomInset),
            modifier = modifier.fillMaxSize().background(NetstatColors.Screen),
        ) {
            itemsIndexed(fields) { index, field ->
                CardRowDivider()
                KeyValueRow(
                    name = field.key,
                    // KeyValueRow masks the sentinel itself, so hand it over rather than the
                    // decoded text (percent-decoding leaves the sentinel intact, but not by rule).
                    value = if (field.redacted) REDACTION_SENTINEL else field.value,
                    tags = if (field.decoded) listOf("decoded") else emptyList(),
                    modifier = if (index == currentRow) {
                        Modifier.background(NetstatColors.CurrentMatchRow)
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}

internal fun parseFormData(text: String): List<FormField> =
    text.split("&").mapNotNull { pair ->
        if (pair.isEmpty()) return@mapNotNull null
        val parts = pair.split("=", limit = 2)
        val rawKey = parts[0]
        val rawValue = parts.getOrElse(1) { "" }
        val key = urlDecode(rawKey)
        val value = urlDecode(rawValue)
        FormField(
            key = key,
            value = value,
            decoded = value != rawValue,
            redacted = rawValue == REDACTION_SENTINEL,
        )
    }

private fun urlDecode(raw: String): String =
    runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 320)
@Composable
private fun FormDataRendererPreview() {
    NetstatTheme {
        Column {
            FormDataBody(
                body = "username=ada%40example.com&password=**&remember=true&redirect=%2Faccount%2Foverview"
                    .toByteArray(),
                params = RenderParams(),
            )
        }
    }
}
