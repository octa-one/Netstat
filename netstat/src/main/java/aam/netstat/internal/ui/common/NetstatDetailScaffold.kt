package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The frame every drill screen shares: the flat app bar, the confirmation snackbar host, and the
 * spinner shown while the transaction is still being read.
 *
 * Before this, eight screens hand-assembled the same Scaffold and three others silently skipped the
 * loading state and flashed blank instead — the inconsistency is gone because there is one frame.
 */
@Composable
internal fun NetstatDetailScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleBadge: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    showDivider: Boolean = true,
    loading: Boolean = false,
    /** Lifts the confirmation snackbar clear of a screen's own floating chrome (2k over 1e's FAB). */
    snackbarModifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = NetstatColors.Screen,
        // The bottom edge is the content's (see NetstatInsets) — every screen under this frame
        // scrolls beneath the navigation bar and pads its own last row clear of it.
        contentWindowInsets = NetstatContentInsets,
        snackbarHost = { NetstatSnackbarHost(LocalNetstatSnackbar.current, snackbarModifier) },
        bottomBar = bottomBar,
        topBar = {
            NetstatTopBar(
                title = title,
                onBack = onBack,
                subtitle = subtitle,
                titleBadge = titleBadge,
                actions = actions,
                showDivider = showDivider,
            )
        },
    ) { innerPadding ->
        if (loading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            content(innerPadding)
        }
    }
}

/**
 * The app bar's ⋮ affordance: the button, its open/closed state and the popup in one place, so a
 * screen only declares the items. [content] receives the dismiss callback to close the menu.
 */
@Composable
internal fun NetstatOverflowAction(
    contentDescription: String = "More",
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = contentDescription, tint = NetstatColors.TextSecondary)
        }
        NetstatMenu(expanded = open, onDismissRequest = { open = false }) {
            content { open = false }
        }
    }
}
