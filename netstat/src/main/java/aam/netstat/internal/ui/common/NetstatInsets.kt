package aam.netstat.internal.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Edge-to-edge, in one rule: **the window is the screen**, and the bottom system bar is something
 * drawn over it rather than a region the app is kept out of. A list runs under the navigation bar
 * and keeps scrolling there; what the app adds is spacing *inside* the scroll, so the last row can
 * still be read and reached.
 *
 * The alternative — letting the Scaffold pad the content down — buys the same safety and costs the
 * illusion: the feed ends in a band of dead background, and every scrolling screen stops short of
 * an edge the design draws to.
 *
 * Three pieces, and a screen normally needs one of each:
 * - [NetstatContentInsets] on the Scaffold, so it stops reserving the bottom edge (and keeps
 *   reserving the sides, where a cutout or a landscape bar leaves nowhere to scroll *to*).
 * - [systemBottomInset] added to the innermost bottom padding of whatever scrolls.
 * - [aboveSystemBottom] on chrome that floats over the content instead of scrolling with it.
 */

/** What the navigation bar (or the gesture pill) covers at the bottom of the window. */
@Composable
internal fun systemBottomInset(): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Lifts floating chrome clear of the navigation bar — and of the keyboard when that is up.
 *
 * The union of the two, never the sum: the keyboard already covers the navigation bar, and padding
 * for both would leave a search field hanging a bar's height above the keys.
 */
@Composable
internal fun Modifier.aboveSystemBottom(): Modifier =
    windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))

/**
 * Bottom spacing for a modal sheet: the navigation bar, unless the keyboard is up and already
 * covering it.
 *
 * A raw value rather than [aboveSystemBottom], because a sheet lives in its own window and the
 * insets reported inside it are already spent — `windowInsetsPadding` there measures zero and the
 * footer ends up under the bar.
 */
@Composable
internal fun sheetBottomSpacing(): Dp {
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    return if (keyboard > 0.dp) 0.dp else systemBottomInset()
}

/**
 * `contentWindowInsets` for a Netstat Scaffold **with an app bar**: the sides stay reserved, the top
 * belongs to the bar (which insets itself) and the bottom belongs to the content.
 */
internal val NetstatContentInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

/**
 * The same for a screen with no app bar — the list. Nothing else is going to keep its header out
 * from under the status bar, so the Scaffold still reserves the top; only the bottom is given up.
 */
internal val NetstatContentInsetsNoTopBar: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
