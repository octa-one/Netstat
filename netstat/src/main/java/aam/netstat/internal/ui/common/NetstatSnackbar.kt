package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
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
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The dark confirmation snackbar of design 2k — every copy button (and undoable action) routes its
 * feedback through this.
 *
 * Only the *surface* is ours. Everything underneath it is Material's [SnackbarHostState]: at most
 * one bar at a time, the enter/exit animation, the timeout (lengthened when a screen reader is on),
 * and the round trip that turns a tap on the action into a [SnackbarResult]. This used to be a
 * `mutableStateOf` and a `delay`, which is the easy 90% of a snackbar and none of the rest.
 *
 * The shape of the wrapper is the one the platform documents for a custom-looking snackbar: keep
 * the default host for its animation and timing, and pass the appearance through the `snackbar`
 * slot with the extra state carried on a [SnackbarVisuals] of our own.
 *
 * Usage: hold a [NetstatSnackbarState] (via [rememberNetstatSnackbarState]), place a
 * [NetstatSnackbarHost] where the design wants it (e.g. the Scaffold `snackbarHost` slot), and call
 * [NetstatSnackbarState.show] after the action.
 */
@Stable
internal class NetstatSnackbarState internal constructor(
    internal val hostState: SnackbarHostState = SnackbarHostState(),
    private val scope: CoroutineScope? = null,
) {
    /**
     * The bar on screen, or null when there is none — what a caller watches to know that an offer
     * it made through [show] (an Undo) has expired and its pending state can be dropped.
     */
    val current: SnackbarData? get() = hostState.currentSnackbarData

    /**
     * Raises a confirmation, replacing whatever is on screen.
     *
     * Replacing rather than queueing is the point of the wrapper: Material queues, and a queue is
     * right for messages that each need reading, wrong for "copied" — three quick copies would
     * otherwise mean twelve seconds of snackbars for one gesture each.
     *
     * A [NetstatSnackbarState] with no scope (the [LocalNetstatSnackbar] fallback used by previews
     * and tests) drops the call, which is what "nothing renders" means there.
     */
    fun show(
        message: String,
        actionLabel: String? = null,
        showCheck: Boolean = true,
        onAction: (() -> Unit)? = null,
    ) {
        val scope = scope ?: return
        scope.launch {
            hostState.currentSnackbarData?.dismiss()
            val result = hostState.showSnackbar(NetstatSnackbarVisuals(message, actionLabel, showCheck))
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

/**
 * What the host needs that [SnackbarVisuals] does not carry: whether this confirmation gets the
 * green check. `withDismissAction` stays false — the design draws no ✕, and the platform only
 * recommends one for a bar that never times out, which this is not.
 */
private class NetstatSnackbarVisuals(
    override val message: String,
    override val actionLabel: String?,
    val showCheck: Boolean,
) : SnackbarVisuals {
    override val withDismissAction: Boolean = false

    /**
     * Material's own short timeout rather than the design's 2.5s: it is the one that gets extended
     * when a screen reader is on, and a confirmation that vanishes before it is read is not one.
     */
    override val duration: SnackbarDuration = SnackbarDuration.Short
}

@Composable
internal fun rememberNetstatSnackbarState(): NetstatSnackbarState {
    val scope = rememberCoroutineScope()
    return remember(scope) { NetstatSnackbarState(SnackbarHostState(), scope) }
}


/** Material's host, drawing the design's surface in its slot. */
@Composable
internal fun NetstatSnackbarHost(state: NetstatSnackbarState, modifier: Modifier = Modifier) {
    SnackbarHost(
        hostState = state.hostState,
        // Floating chrome, so it clears the navigation bar itself — the Scaffold no longer does.
        modifier = modifier.aboveSystemBottom(),
    ) { data ->
        NetstatSnackbar(
            message = data.visuals.message,
            actionLabel = data.visuals.actionLabel,
            showCheck = (data.visuals as? NetstatSnackbarVisuals)?.showCheck ?: true,
            // performAction() is what resolves the awaiting show() to ActionPerformed; calling the
            // caller's lambda here instead would run it and leave the bar up.
            onAction = data.visuals.actionLabel?.let { { data.performAction() } },
        )
    }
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
            .background(NetstatColors.SnackBg, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showCheck) {
            Icon(Icons.Default.Check, contentDescription = null, tint = NetstatColors.SnackCheck, modifier = Modifier.size(18.dp))
        }
        Text(
            message,
            style = NetstatType.Hint.copy(color = NetstatColors.SnackText),
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null) {
            Text(
                actionLabel,
                style = NetstatType.CardTitle.copy(fontSize = 13.5.sp),
                color = NetstatColors.SnackAction,
                modifier = Modifier.clickable(enabled = onAction != null, onClick = debounced { onAction?.invoke() }),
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

/** Copies [text] to the clipboard — the one path every copy affordance in the app takes. */
internal fun interface CopyAction {
    operator fun invoke(text: String)
}

/**
 * The copy affordance: writes the clipboard, and says nothing.
 *
 * It used to raise the design's 2k snackbar. From Android 13 the platform posts its own popup on
 * every clipboard write, so that was two acknowledgements of one tap; below 13 there is none, and
 * keeping ours only there would have given the older, plainer platform the nicer treatment. So the
 * confirmation is gone everywhere, along with the message each call site used to have to invent.
 *
 * What is *not* left to the platform is the preview inside that popup. Android 13 shows what was
 * copied, and what this app copies is captured traffic — an `Authorization` header, a session
 * cookie, a response body. The clip is marked sensitive, so the popup confirms the copy without
 * putting a token on screen.
 */
@Composable
internal fun rememberCopyAction(): CopyAction {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalNetstatSnackbar.current
    return remember(clipboard, scope, snackbar) {
        CopyAction { text ->
            if (text.length > MAX_CLIPBOARD_CHARS) {
                snackbar.show("Too large for the clipboard. Use Export instead.", showCheck = false)
            } else {
                scope.launch { clipboard.setClipEntry(sensitiveClip(text)) }
            }
        }
    }
}

private fun sensitiveClip(text: String): ClipEntry {
    val data = ClipData.newPlainText(CLIP_LABEL, text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        data.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    return ClipEntry(data)
}

/**
 * A clip travels to the system in one binder transaction, which holds about 1 MB shared with
 * whatever else the process is sending. Past that the copy is a crash, not an error.
 */
internal const val MAX_CLIPBOARD_CHARS = 200_000

/** What the system clipboard UI calls whatever it took from here. */
private const val CLIP_LABEL = "Netstat"
