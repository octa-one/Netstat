package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * The flat detail-screen top bar: screen-colored container, back arrow, Roboto 15 title
 * (with an optional inline [titleBadge] chip) over a mono muted [subtitle], trailing
 * [actions], and an optional 1dp hairline under the bar ([showDivider]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetstatTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleBadge: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    showDivider: Boolean = false,
) {
    Column(modifier) {
        TopAppBar(
            title = {
                Column {
                    if (titleBadge != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = NetstatType.ScreenTitle)
                            Spacer(Modifier.width(7.dp))
                            titleBadge()
                        }
                    } else {
                        Text(title, style = NetstatType.ScreenTitle)
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
        )
        if (showDivider) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.AppBarDivider))
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatTopBarPreview() {
    NetstatTheme {
        NetstatTopBar(
            title = "Response",
            subtitle = "GET /api/v2/feed",
            onBack = {},
            showDivider = true,
            actions = {
                IconButton(onClick = {}) {
                    Icon(Icons.Default.Share, contentDescription = "Export", tint = NetstatColors.TextSecondary)
                }
            },
        )
    }
}
