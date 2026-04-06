package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.json.JsonViewer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal class JsonRenderer : BodyRenderer {
    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.contains("json", ignoreCase = true) ||
            (body.isNotEmpty() && (body[0] == '{'.code.toByte() || body[0] == '['.code.toByte()))
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        JsonViewer(body = body, params = params, modifier = modifier)
    }
}
