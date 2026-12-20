package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp

/**
 * The hairline content scrolls under when something fixed sits above it — an app bar, the filter
 * chips, a sheet's title. Without it a card leaving the top is cut off by nothing one can see; at
 * rest there is nothing to cut, and no line.
 *
 * Goes on the viewport, so *before* `verticalScroll` in a modifier chain: after it, the line would
 * scroll away with the content. A pane that already has a fixed rule over it (the code surface) does
 * not need this one.
 */
@Composable
internal fun Modifier.scrollEdge(state: ScrollableState): Modifier = scrollEdge(state.canScrollBackward)

/** For a scroll no [ScrollableState] describes; [scrolled] is whether anything is above the edge. */
@Composable
internal fun Modifier.scrollEdge(scrolled: Boolean): Modifier {
    val alpha = animateFloatAsState(if (scrolled) 1f else 0f, label = "scroll edge")
    // Stronger than the divider tokens, which are set for 1dp and vanish at half of it.
    val color = NetstatColors.DotSeparator
    return drawWithContent {
        drawContent()
        // Whole pixels: a fraction of one would be smeared over two by antialiasing.
        val height = 0.5.dp.roundToPx().coerceAtLeast(1).toFloat()
        if (alpha.value > 0f) drawRect(color, Offset.Zero, Size(size.width, height), alpha.value)
    }
}
