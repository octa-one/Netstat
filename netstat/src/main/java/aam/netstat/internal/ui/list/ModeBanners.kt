package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.BannerAction
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

// Over the list while a mode someone switched on changes what it shows. One shape for all of them:
// what is on, what that means for the list, and the button that ends it. Amber, because the list
// below is not the whole or not the real picture; in the card grey they read as two more rows.

private val ModeBannerPadding = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)

/** 2p: capture stopped, the list is frozen until Resume. */
@Composable
internal fun PausedBanner(onResume: () -> Unit) {
    StateBanner(
        tone = BannerTone.Warning,
        title = "Capture paused",
        subtitle = "New requests are not recorded",
        icon = Icons.Default.Pause,
        action = BannerAction("Resume", onResume),
        modifier = ModeBannerPadding,
    )
}

/** While any rule can change a call: what is below may not be the server's. A tap opens the rules. */
@Composable
internal fun MocksBanner(count: Int, onOpen: () -> Unit, onTurnOff: () -> Unit) {
    StateBanner(
        tone = BannerTone.Warning,
        title = if (count == 1) "1 mock is on" else "$count mocks are on",
        subtitle = "Some answers may not be real",
        icon = Icons.Default.TheaterComedy,
        action = BannerAction("Turn off", onTurnOff),
        onClick = onOpen,
        onClickLabel = "Open mocks",
        modifier = ModeBannerPadding,
    )
}

// --- Previews ---

@Composable
private fun ModeBanners(dark: Boolean) {
    NetstatTheme(darkTheme = dark) {
        Column(Modifier.background(NetstatColors.Screen).padding(top = 10.dp)) {
            PausedBanner(onResume = {})
            MocksBanner(2, onOpen = {}, onTurnOff = {})
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                TransactionListItem(ListPreviewData.get200.copy(mocked = true), onClick = {})
            }
        }
    }
}

@Preview(widthDp = 320)
@Composable
private fun ModeBannersPreview() = ModeBanners(dark = false)

@Preview(widthDp = 320)
@Composable
private fun ModeBannersDarkPreview() = ModeBanners(dark = true)
