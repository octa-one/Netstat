package aam.netstat.internal.ui.common

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * [onClick], which ignores a second tap that follows the first at once. For a button that does
 * something: save, delete, copy, undo. Not for what is meant to be tapped quickly, such as "next
 * match", a switch or a filter pill.
 *
 * Opening and closing pages needs none of this: a page that is no longer on top cannot navigate
 * (`NetstatNavHost`), whichever two of its rows were tapped.
 */
@Composable
internal fun debounced(onClick: () -> Unit): () -> Unit {
    val current by rememberUpdatedState(onClick)
    return remember {
        val gate = ClickGate()
        val click = { if (gate.pass(SystemClock.uptimeMillis())) current() }
        click
    }
}

/** Lets a click through at once, then none for [WINDOW_MS]. A click it stops does not prolong that. */
internal class ClickGate {
    private var last: Long? = null

    fun pass(now: Long): Boolean {
        if (last?.let { now - it < WINDOW_MS } == true) return false
        last = now
        return true
    }

    companion object {
        /** Longer than a double tap, and than a page takes to slide away under the finger. */
        const val WINDOW_MS = 500L
    }
}
