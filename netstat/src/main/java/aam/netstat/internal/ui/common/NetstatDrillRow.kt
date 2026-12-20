package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A card that drills into another screen: an optional icon tile, the title with an optional badge
 * and right-aligned [meta], an optional [subtitle] beneath, and the trailing chevron.
 *
 * One row for every drill in the app — the Request / Response / Query parameters / Cookies /
 * Security cards of 1d, the WebSocket screens' "Upgrade request" and "View all N frames" (2r/2t),
 * and the frame's "Connection" row (1n) — which previously carried three separate copies of the
 * same anatomy.
 */
@Composable
internal fun NetstatDrillRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = NetstatColors.TextSecondary,
    iconBg: Color = NetstatColors.Field,
    badgeText: String? = null,
    badgeContent: Color = NetstatColors.RequestBlue,
    badgeContainer: Color = NetstatColors.RequestBlueContainer,
    meta: String? = null,
    subtitle: String? = null,
    subtitleMono: Boolean = true,
) {
    NetstatCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                IconTile(icon, tint = iconTint, background = iconBg)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                // On a narrow phone the meta takes a line of its own rather than breaking inside a size.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = NetstatType.CardTitle)
                        if (badgeText != null) {
                            Spacer(Modifier.width(8.dp))
                            Pill(badgeText, RoleColors(badgeContent, badgeContainer))
                        }
                    }
                    if (meta != null) Text(meta, style = NetstatType.Meta.copy(fontSize = 11.sp))
                }
                if (subtitle != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        subtitle,
                        style = if (subtitleMono) {
                            NetstatType.Meta.copy(fontSize = 11.5.sp)
                        } else {
                            NetstatType.Body.copy(fontSize = 11.5.sp, color = NetstatColors.TextMuted)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = NetstatColors.TextMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatDrillRowPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NetstatDrillRow(
                title = "Request",
                onClick = {},
                icon = Icons.Default.ArrowUpward,
                iconTint = NetstatColors.RequestBlue,
                iconBg = NetstatColors.RequestBlueContainer,
                badgeText = "application/json",
                meta = "1.2 KB",
                subtitle = """{"name":"Ada"}""",
            )
            NetstatDrillRow(
                title = "Cookies",
                onClick = {},
                icon = Icons.Default.Cookie,
                subtitle = "2 sent · 1 set",
            )
            NetstatDrillRow(
                title = "View all 41 frames",
                onClick = {},
                subtitle = "Filters the list to this socket",
                subtitleMono = false,
            )
        }
    }
}
