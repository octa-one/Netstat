package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The headers card (1e/1f/1o/1m): a title over hairline-separated [KeyValueRow]s, behind the
 * [expanded] flag the caller owns.
 *
 * There is one of these, and it opens. An always-open variant existed for the WebSocket handshake
 * cards, on the reasoning that there the rows *are* the card — but on that screen the headers are
 * reference material next to the frames, and open by default they cost a screenful to say what the
 * screen already said. A card that can be shut needs no second component.
 *
 * It is a [NetstatSectionCard], so the rules between its rows and the air under the last one are
 * not its to decide. With no rows there is nothing to open, so the chevron and the click target go
 * and the title stays: that an exchange carried no headers is a fact about it, and a card that
 * vanishes reads as a screen that forgot to load.
 *
 * [expanded] alone drives the reveal, so the only thing that can play it is the user opening the
 * card — rows arriving while the screen is already up grow content that is already visible.
 *
 * The open list grows with its content and has no scroll of its own: every caller is inside a
 * scrolling surface already, and a card that scrolled internally would be a second scroll region
 * competing with the one around it for the same drag.
 */
@Composable
internal fun HeadersCard(
    headers: List<Pair<String, List<String>>>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Headers",
    count: Int? = headers.size,
    trailing: (@Composable () -> Unit)? = null,
) {
    val toggle = onToggle.takeIf { headers.isNotEmpty() }
    // One chevron that turns, not two glyphs that swap: the rotation is what says the card opened,
    // and it runs for as long as the rows below it so the two read as one gesture. Collapsed points
    // along the reading direction, so the sign follows the layout direction rather than relying on
    // an auto-mirrored asset that a rotation would mirror again.
    val collapsedAngle = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 0f else collapsedAngle,
        animationSpec = tween(CardRevealMillis, easing = FastOutSlowInEasing),
        label = "headersChevron",
    )
    NetstatSectionCard(
        title = title,
        modifier = modifier,
        count = count,
        onClick = toggle,
        leadingIcon = toggle?.let {
            {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = NetstatColors.TextSecondary,
                    modifier = Modifier.size(20.dp).rotate(chevronAngle),
                )
            }
        },
        trailing = trailing,
        revealed = expanded,
    ) {
        headers.forEach { (name, values) ->
            row { KeyValueRow(name = name, value = values.joinToString(", ")) }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun HeadersCardPreview() {
    val headers = listOf(
        "Content-Type" to listOf("application/json"),
        "Cache-Control" to listOf("no-cache"),
        "Authorization" to listOf("**"),
    )
    NetstatTheme {
        Column(Modifier.padding(12.dp)) {
            HeadersCard(headers = headers, expanded = true, onToggle = {})
            Spacer(Modifier.padding(6.dp))
            // Closed, with a chip for a summary — the WebSocket handshake cards of 1m.
            HeadersCard(
                headers = headers,
                expanded = false,
                onToggle = {},
                title = "Upgrade request",
                trailing = { Pill("GET") },
            )
            Spacer(Modifier.padding(6.dp))
            // Nothing captured: the title and its 0, no chevron (the card is not openable).
            HeadersCard(headers = emptyList(), expanded = false, onToggle = {})
        }
    }
}
