package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.json.JsonViewer
import aam.netstat.internal.ui.detail.json.rememberJsonDocumentState
import aam.netstat.internal.ui.detail.rememberBodyViewState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal class JsonRenderer : BodyRenderer {
    override val supportsWrap: Boolean = true

    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("json", ignoreCase = true) ||
            (body.isNotEmpty() && (body[0] == '{'.code.toByte() || body[0] == '['.code.toByte()))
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
            document = rememberJsonDocumentState(),
            modifier = modifier,
        )
    }
}
