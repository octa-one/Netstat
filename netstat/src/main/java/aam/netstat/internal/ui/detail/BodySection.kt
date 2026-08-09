package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.json.JsonDocumentState
import aam.netstat.internal.ui.detail.json.JsonViewer
import aam.netstat.internal.ui.detail.json.rememberJsonDocumentState
import aam.netstat.internal.ui.detail.renderers.BodyView
import aam.netstat.internal.ui.detail.renderers.ByteArrayHexSource
import aam.netstat.internal.ui.detail.renderers.FileHexSource
import aam.netstat.internal.ui.detail.renderers.FormDataBody
import aam.netstat.internal.ui.detail.renderers.FormDataRenderer
import aam.netstat.internal.ui.detail.renderers.GraphQlBody
import aam.netstat.internal.ui.detail.renderers.GraphQlRenderer
import aam.netstat.internal.ui.detail.renderers.HEX_LABEL
import aam.netstat.internal.ui.detail.renderers.HexBody
import aam.netstat.internal.ui.detail.renderers.ImageBody
import aam.netstat.internal.ui.detail.renderers.ImageRenderer
import aam.netstat.internal.ui.detail.renderers.JsonRenderer
import aam.netstat.internal.ui.detail.renderers.RAW_LABEL
import aam.netstat.internal.ui.detail.renderers.StreamBody
import aam.netstat.internal.ui.detail.renderers.StreamRenderer
import aam.netstat.internal.ui.detail.renderers.XmlBody
import aam.netstat.internal.ui.detail.renderers.XmlRenderer
import aam.netstat.internal.ui.detail.renderers.decodeImage
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * Bodies at or below this size are held in memory for the decoded views (JSON tree, XML, form).
 * Above it the screen falls back to the file-backed text view — design 2f's amber notice.
 */
internal const val BODY_INLINE_LIMIT = 1_500_000L

/** The pill label design 2f substitutes for the decoded view once a body is over the limit. */
internal const val TEXT_LABEL = "Text"

/** Views that never search: hex bytes (2b/2g) and the image preview (2c) report 0/0. */
internal fun BodyView.supportsSearch(): Boolean =
    label != HEX_LABEL && renderer?.supportsSearch != false

/**
 * The body card's code area: renders whichever [BodyView] the pill row selected.
 *
 * Every question the renderers ask — is the search on, what is it, which occurrence, do lines wrap
 * — is answered by [state], which lives in a ViewModel; [json] carries the parsed tree and its
 * folds for the JSON view. Nothing about how a body is being read is stored in this composition.
 */
@Composable
internal fun BodySection(
    view: BodyView,
    bytes: ByteArray?,
    file: File?,
    state: BodyViewState,
    json: JsonDocumentState,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    showLineFooter: Boolean = false,
    emptyTitle: String = "No body",
    emptyMessage: String? = null,
    /**
     * The body is still arriving — a `text/event-stream` response that has not closed. Only the
     * stream view acts on it (caret, follow-the-tail); it is never inferred from the bytes, because
     * a finished stream and a paused one look identical on disk.
     */
    streaming: Boolean = false,
) {
    if (bytes == null && file == null) {
        // Design 2x — see emptyBodyTitle / emptyBodyMessage for the captured-data wording.
        EmptyBodyState(title = emptyTitle, modifier = modifier, message = emptyMessage)
        return
    }

    val options = state.options
    val currentMatchIndex = state.currentMatchIndex
    val onMatchesChanged: (Int) -> Unit = state::reportMatches
    val params = remember(state.wrapLines, state.activeQuery) {
        RenderParams(lineBreak = state.wrapLines, searchQuery = state.activeQuery)
    }

    // Views without a search engine keep the counter honest instead of leaving a stale count.
    LaunchedEffect(view.label, params.searchQuery, options) {
        if (!view.supportsSearch()) onMatchesChanged(0)
    }

    val renderer = view.renderer
    when {
        renderer is JsonRenderer && bytes != null -> JsonViewer(
            body = bytes,
            state = state,
            document = json,
            modifier = modifier,
            bottomInset = bottomInset,
        )

        renderer is XmlRenderer && bytes != null -> XmlBody(
            body = bytes,
            params = params,
            modifier = modifier,
            options = options,
            currentMatchIndex = currentMatchIndex,
            onMatchesChanged = onMatchesChanged,
            bottomInset = bottomInset,
        )

        renderer is GraphQlRenderer && bytes != null -> GraphQlBody(
            body = bytes,
            params = params,
            modifier = modifier,
            options = options,
            currentMatchIndex = currentMatchIndex,
            onMatchesChanged = onMatchesChanged,
            bottomInset = bottomInset,
        )

        renderer is StreamRenderer && bytes != null -> StreamBody(
            body = bytes,
            params = params,
            modifier = modifier,
            options = options,
            onMatchesChanged = onMatchesChanged,
            bottomInset = bottomInset,
            streaming = streaming,
        )

        renderer is FormDataRenderer && bytes != null -> FormDataBody(
            body = bytes,
            params = params,
            modifier = modifier,
            options = options,
            currentMatchIndex = currentMatchIndex,
            onMatchesChanged = onMatchesChanged,
            bottomInset = bottomInset,
        )

        // Images decode straight from the body file, so they are not bound by BODY_INLINE_LIMIT.
        renderer is ImageRenderer -> {
            val image = remember(bytes, file) { decodeImage(bytes, file) }
            ImageBody(image = image, modifier = modifier, bottomInset = bottomInset)
        }

        view.label == HEX_LABEL -> CodeSurface(modifier) {
            val source = remember(bytes, file) {
                if (bytes != null) ByteArrayHexSource(bytes) else FileHexSource(file!!)
            }
            HexBody(source = source, bottomInset = bottomInset)
        }

        // A host-registered renderer: hand it the bytes inside the shared code surface.
        renderer != null && bytes != null -> CodeSurface(modifier) {
            renderer.Render(
                body = bytes,
                params = params,
                modifier = Modifier.fillMaxSize().padding(bottom = bottomInset),
            )
        }

        // Raw / Text: the file-backed virtualized viewer (byte-offset search, no full decode).
        file != null -> VirtualizedBodyViewer(
            file = file,
            state = state,
            modifier = modifier,
            bottomInset = bottomInset,
            showLineFooter = showLineFooter,
        )

        // No file on disk (previews, evicted body): fall back to the in-memory text.
        bytes != null -> CodeSurface(modifier) {
            val text = remember(bytes) { String(bytes, Charsets.UTF_8) }
            LaunchedEffect(text, params.searchQuery, options) {
                onMatchesChanged(searchCount(text, params.searchQuery, options))
            }
            SelectionContainer {
                Text(
                    text = highlightSearch(text, params.searchQuery, options),
                    style = NetstatType.Code,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }

        else -> BodyPlaceholder("Body file not found", modifier)
    }
}

@Composable
private fun BodyPlaceholder(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
        Text(text, style = NetstatType.Body.copy(color = NetstatColors.TextMuted), modifier = Modifier.padding(16.dp))
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 200)
@Composable
private fun BodySectionNoBodyPreview() {
    NetstatTheme {
        BodySection(
            view = BodyView(RAW_LABEL, null),
            bytes = null,
            file = null,
            state = rememberBodyViewState(),
            json = rememberJsonDocumentState(),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 300)
@Composable
private fun BodySectionHexPreview() {
    NetstatTheme {
        BodySection(
            view = BodyView(HEX_LABEL, null),
            bytes = "{\"data\":{\"users\":[{\"id\":8842}]}}".toByteArray(),
            file = null,
            state = rememberBodyViewState(),
            json = rememberJsonDocumentState(),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 320)
@Composable
private fun BodySectionFormPreview() {
    NetstatTheme {
        BodySection(
            view = BodyView("Form", FormDataRenderer()),
            bytes = "username=ada%40example.com&password=**&remember=true".toByteArray(),
            file = null,
            state = rememberBodyViewState(),
            json = rememberJsonDocumentState(),
        )
    }
}
