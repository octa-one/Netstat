package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The dark confirmation snackbar of design 2k — every copy button (and undoable action)
 * routes its feedback through this instead of a stock M3 Snackbar.
 *
 * Usage: hold a [NetstatSnackbarState] (via [rememberNetstatSnackbarState]), place a
 * [NetstatSnackbarHost] over the screen content (e.g. the Scaffold `snackbarHost` slot),
 * and call [NetstatSnackbarState.show] after the action.
 */
@Stable
internal class NetstatSnackbarState {
    var current by mutableStateOf<NetstatSnackbarData?>(null)
        private set

    fun show(
        message: String,
        actionLabel: String? = null,
        showCheck: Boolean = true,
        onAction: (() -> Unit)? = null,
    ) {
        current = NetstatSnackbarData(message, actionLabel, showCheck, onAction)
    }

    fun dismiss() {
        current = null
    }
}

internal class NetstatSnackbarData(
    val message: String,
    val actionLabel: String?,
    val showCheck: Boolean,
    val onAction: (() -> Unit)?,
)

@Composable
internal fun rememberNetstatSnackbarState(): NetstatSnackbarState = remember { NetstatSnackbarState() }

private const val AUTO_DISMISS_MS = 2_500L

private val SnackBg = Color(0xFF2F3033)
private val SnackText = Color(0xFFF2F0F7)
private val SnackAction = Color(0xFFAFC6FF)
private val SnackCheck = Color(0xFFB8F2C9)

/** Hosts the currently shown snackbar (if any) and auto-dismisses it. */
@Composable
internal fun NetstatSnackbarHost(state: NetstatSnackbarState, modifier: Modifier = Modifier) {
    val data = state.current ?: return
    LaunchedEffect(data) {
        delay(AUTO_DISMISS_MS)
        if (state.current === data) state.dismiss()
    }
    NetstatSnackbar(
        message = data.message,
        actionLabel = data.actionLabel,
        showCheck = data.showCheck,
        onAction = data.onAction?.let { action -> { action(); state.dismiss() } },
        // Floating chrome, so it clears the navigation bar itself — the Scaffold no longer does.
        modifier = modifier.aboveSystemBottom(),
    )
}

/** The snackbar surface itself (design 2k): dark card, check glyph, message, optional action. */
@Composable
internal fun NetstatSnackbar(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    showCheck: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .shadow(10.dp, RoundedCornerShape(14.dp))
            .background(SnackBg, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showCheck) {
            Icon(Icons.Default.Check, contentDescription = null, tint = SnackCheck, modifier = Modifier.size(18.dp))
        }
        Text(
            message,
            style = NetstatType.Hint.copy(color = SnackText),
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null) {
            Text(
                actionLabel,
                style = NetstatType.CardTitle.copy(fontSize = 13.5.sp),
                color = SnackAction,
                modifier = Modifier.clickable(enabled = onAction != null) { onAction?.invoke() },
            )
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatSnackbarPreview() {
    NetstatTheme {
        Box(Modifier.padding(vertical = 8.dp)) {
            NetstatSnackbar(message = "Response body copied", actionLabel = "Undo")
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatSnackbarPlainPreview() {
    NetstatTheme {
        Box(Modifier.padding(vertical = 8.dp)) {
            NetstatSnackbar(message = "URL copied")
        }
    }
}

/**
 * The snackbar every screen confirms into. Provided once by [NetstatSnackbarScope] so a nested
 * composable can confirm a copy without having the state threaded down to it — the pattern that
 * previously forced nullable `snackbar?.show(...)` parameters through the detail screens.
 *
 * Falls back to a detached state (Compose previews, tests): showing still works, nothing renders.
 */
internal val LocalNetstatSnackbar = compositionLocalOf { NetstatSnackbarState() }

/** Provides the ambient [NetstatSnackbarState]. Screens still place their own host where the design wants it. */
@Composable
internal fun NetstatSnackbarScope(content: @Composable () -> Unit) {
    val state = rememberNetstatSnackbarState()
    CompositionLocalProvider(LocalNetstatSnackbar provides state, content = content)
}

/** Copies [text] and confirms it (design 2k) — the one path every copy affordance takes. */
internal fun interface CopyAction {
    operator fun invoke(text: String, confirmation: String)
}

/**
 * The copy affordance of design 2k: writes the clipboard and raises the confirmation snackbar.
 * Every copy button in the app goes through this, so the confirmation cannot be forgotten at a
 * single call site.
 */
@Composable
internal fun rememberCopyAction(): CopyAction {
    val clipboard = LocalClipboardManager.current
    val snackbar = LocalNetstatSnackbar.current
    return remember(clipboard, snackbar) {
        CopyAction { text, confirmation ->
            clipboard.setText(AnnotatedString(text))
            snackbar.show(confirmation)
        }
    }
}
