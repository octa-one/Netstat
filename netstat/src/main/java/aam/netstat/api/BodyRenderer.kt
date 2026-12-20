package aam.netstat.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * How the body screen asks a [BodyRenderer] to draw: [lineBreak] when the user turned soft wrap on
 * (only offered if [BodyRenderer.supportsWrap]), [searchQuery] while a body search is active.
 *
 * A plain class rather than a `data class`, so there is no `copy` or `componentN` for a new field
 * to break. Renderers only read it, so adding a property later is safe for them; it still compares
 * by value, which Compose relies on.
 */
public class RenderParams(
    public val lineBreak: Boolean = false,
    public val searchQuery: String? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is RenderParams && lineBreak == other.lineBreak && searchQuery == other.searchQuery

    override fun hashCode(): Int = 31 * lineBreak.hashCode() + (searchQuery?.hashCode() ?: 0)

    override fun toString(): String = "RenderParams(lineBreak=$lineBreak, searchQuery=$searchQuery)"
}

public interface BodyRenderer {
    public fun canRender(contentType: String, body: ByteArray): Boolean

    /**
     * Whether [Render] reflows its content when [RenderParams.lineBreak] is set. Only views that
     * declare this get the body toolbar's soft-wrap button — leave it `false` for renderers whose
     * layout is fixed (an image, a byte grid), and the button is hidden rather than doing nothing.
     */
    public val supportsWrap: Boolean get() = false

    /**
     * Whether [Render] highlights [RenderParams.searchQuery]. A renderer that opts out reports no
     * matches, so the body card hides the search affordance instead of always showing "0 of 0".
     */
    public val supportsSearch: Boolean get() = true

    @Composable
    public fun Render(body: ByteArray, params: RenderParams, modifier: Modifier)
}
