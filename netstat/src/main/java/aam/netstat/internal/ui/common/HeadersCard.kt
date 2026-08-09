package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * The "headers" card: a section header over hairline-separated [KeyValueRow]s.
 *
 * Covers both shapes the design uses — the body screens' collapsible card with a count chip and a
 * copy button (1e/1f/1o), and the WebSocket handshake cards that are always open and carry a
 * method or status chip instead (1m). Pass [onToggle] for the collapsible form; leave it null and
 * the rows are always shown.
 *
 * An empty list still draws the header, with its `0` chip and no chevron: that an exchange carried
 * no headers is a fact about it, and a card that vanishes reads as a screen that forgot to load.
 *
 * The open list grows with its content and has no scroll of its own: every caller is inside a
 * scrolling surface already, and a card that scrolled internally would be a second scroll region
 * competing with the one around it for the same drag.
 */
@Composable
internal fun HeadersCard(
    headers: List<Pair<String, List<String>>>,
    modifier: Modifier = Modifier,
    title: String = "Headers",
    count: Int? = headers.size,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = NetstatColors.TextSecondary,
    expanded: Boolean = true,
    onToggle: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    // With no rows there is nothing to open: the chevron and the click target go, the header stays.
    val toggle = onToggle?.takeIf { headers.isNotEmpty() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card),
    ) {
        CardSectionHeader(
            title = title,
            count = count,
            onClick = toggle,
            leadingIcon = leadingIcon?.let {
                {
                    Icon(it, contentDescription = null, tint = leadingIconTint, modifier = Modifier.size(17.dp))
                }
            } ?: toggle?.let {
                {
                    // 1e/1f/2b collapsed: chevron right; 1o expanded: chevron down.
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = NetstatColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
            trailing = trailing,
        )
        if (expanded && headers.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                headers.forEach { (name, values) ->
                    CardRowDivider()
                    KeyValueRow(
                        name = name,
                        value = values.joinToString(", "),
                        modifier = Modifier.background(NetstatColors.Card),
                    )
                }
            }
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
            HeadersCard(headers = headers, onToggle = {})
            androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp))
            HeadersCard(
                headers = headers,
                title = "Upgrade request",
                count = null,
                leadingIcon = Icons.Default.ArrowUpward,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp))
            // Nothing captured: the header and its 0, no chevron (the card is not openable).
            HeadersCard(headers = emptyList(), onToggle = {})
        }
    }
}
