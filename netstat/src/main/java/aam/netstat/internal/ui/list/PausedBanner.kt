package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.netstatCardSurface
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The "Capture paused" card of design 2p: a neutral notice above the filter row explaining that
 * the list is frozen, with a tonal Resume button.
 */
@Composable
internal fun PausedBanner(onResume: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .netstatCardSurface(NetstatColors.NoticeGrey)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(
            Icons.Default.Pause,
            contentDescription = null,
            tint = NetstatColors.TextTertiary,
            modifier = Modifier.size(18.dp),
        )
        Column(Modifier.weight(1f)) {
            Text("Capture paused", style = NetstatType.CardTitle.copy(fontSize = 13.5.sp))
            Text(
                "New requests are not recorded",
                style = NetstatType.BannerSubtitle.copy(fontSize = 11.5.sp, color = NetstatColors.TextMuted),
            )
        }
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(NetstatShapes.Chip)
                .background(NetstatColors.AccentContainer)
                .clickable(onClick = onResume)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = NetstatColors.OnAccentContainer,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "Resume",
                style = NetstatType.Action.copy(fontSize = 13.sp, color = NetstatColors.OnAccentContainer),
            )
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun PausedBannerPreview() {
    NetstatTheme { PausedBanner(onResume = {}) }
}
