package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.json.JsonNode
import aam.netstat.internal.ui.detail.json.JsonViewer
import aam.netstat.internal.ui.detail.rememberBodyDocuments
import aam.netstat.internal.ui.detail.rememberBodyViewState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal const val JSON_LABEL = "JSON"

private const val SNIFF_BYTES = 64

/** The whitespace JSON allows before its first token. */
private val LEADING_WHITESPACE = " \n\r\t".toByteArray()

internal class JsonRenderer : BodyRenderer {
    override val supportsWrap: Boolean = true

    /** Looks like JSON and parses to its end; a body cut by the cap does not, and opens as Raw. */
    override fun canRender(contentType: String, body: ByteArray): Boolean =
        // No bytes: the body is too large to be read here, and its type is all there is to go by.
        claimsJson(contentType, body) && (body.isEmpty() || runCatching { JsonNode.parseAll(body) }.isSuccess)

    private fun claimsJson(contentType: String, body: ByteArray): Boolean {
        if (contentType.contains("json", ignoreCase = true)) return true
        // JSON served as text/plain or with no type at all. A pretty-printed body can start with
        // whitespace, so look at the first token rather than the first byte.
        val first = body.asSequence().take(SNIFF_BYTES)
            .dropWhile { it in LEADING_WHITESPACE }
            .firstOrNull()
        return first == '{'.code.toByte() || first == '['.code.toByte()
    }

    /**
     * The generic [BodyRenderer] path. The body screens call [JsonViewer] directly with their
     * ViewModel's state; only a caller that treats this as a plain renderer lands here, and such a
     * caller has nowhere to keep the tree's folds, so they live in its composition.
     */
    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        JsonViewer(
            body = body,
            state = rememberBodyViewState(params),
            documents = rememberBodyDocuments(),
            modifier = modifier,
        )
    }
}
