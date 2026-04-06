package aam.netstat.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

data class RenderParams(
    val lineBreak: Boolean = false,
)

interface BodyRenderer {
    fun canRender(contentType: String, body: ByteArray): Boolean

    @Composable
    fun Render(body: ByteArray, params: RenderParams, modifier: Modifier)
}
