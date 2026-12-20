package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.common.CardHeaderDivider
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.NetstatDivider
import aam.netstat.internal.ui.common.REDACTION_SENTINEL
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.detail.BodyDocuments
import aam.netstat.internal.ui.detail.BodyLoading
import aam.netstat.internal.ui.detail.BodyViewState
import aam.netstat.internal.ui.detail.clipped
import aam.netstat.internal.ui.detail.hitsByItem
import aam.netstat.internal.ui.detail.hitsOnScreen
import aam.netstat.internal.ui.detail.rememberBodyDocuments
import aam.netstat.internal.ui.detail.rememberBodyViewState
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

internal class FormFields(val fields: List<FormField>)

internal class FormDataRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("x-www-form-urlencoded", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        FormDataBody(body, rememberBodyViewState(params), rememberBodyDocuments(), modifier)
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
    state: BodyViewState,
    documents: BodyDocuments,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    LaunchedEffect(body) { documents.form.load(body) { FormFields(parseFormData(String(body, Charsets.UTF_8))) } }
    val document = documents.form.value
    if (document == null) {
        BodyLoading(modifier)
        return
    }
    val fields = document.fields

    val listState = rememberLazyListState()
    val hits = documents.search.hitsOnScreen(document, state, listState) { rangesIn ->
        hitsByItem(fields.size) { i ->
            val field = fields[i]
            rangesIn(field.key).size + if (field.redacted) 0 else rangesIn(field.value).size
        }
    }
    val currentRow = hits?.items?.getOrNull(state.currentMatchIndex)

    // Own the code surface: the design's rows carry their own hairlines, so unlike the code views
    // there is no 10dp inset between the card chrome and the first row.
    SelectionContainer {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomInset),
            // The first row carries the rule under the chrome, and takes it along when it scrolls.
            modifier = modifier.fillMaxSize().background(NetstatColors.CodeSurface).scrollEdge(listState),
        ) {
            itemsIndexed(fields) { index, field ->
                // The screen's chrome is this list's header, so the first rule closes it off.
                if (index == 0) CardHeaderDivider() else NetstatDivider()
                KeyValueRow(
                    name = field.key.clipped(),
                    // KeyValueRow masks the sentinel itself, so hand it over rather than the
                    // decoded text (percent-decoding leaves the sentinel intact, but not by rule).
                    value = if (field.redacted) REDACTION_SENTINEL else field.value.clipped(),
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
                state = rememberBodyViewState(),
                documents = rememberBodyDocuments(),
            )
        }
    }
}
