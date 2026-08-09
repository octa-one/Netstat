package aam.netstat.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

data class RenderParams(
    val lineBreak: Boolean = false,
    val searchQuery: String? = null,
)

interface BodyRenderer {
    fun canRender(contentType: String, body: ByteArray): Boolean

    /**
     * Whether [Render] reflows its content when [RenderParams.lineBreak] is set. Only views that
     * declare this get the body toolbar's soft-wrap button — leave it `false` for renderers whose
     * layout is fixed (an image, a byte grid), and the button is hidden rather than doing nothing.
     */
    val supportsWrap: Boolean get() = false

    /**
     * Whether [Render] highlights [RenderParams.searchQuery]. A renderer that opts out reports no
     * matches, so the body card hides the search affordance instead of always showing "0 of 0".
     */
    val supportsSearch: Boolean get() = true

    @Composable
    fun Render(body: ByteArray, params: RenderParams, modifier: Modifier)
}
