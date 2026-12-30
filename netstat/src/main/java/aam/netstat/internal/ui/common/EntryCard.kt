package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What the cards of the main list and of the mock rules share: both describe a call, so they are read
// the same way. Coloured marks first, then the title, then the quiet lines.

/** The coloured chips of a card are one size, whatever they say. */
internal val MARK_SIZE = 11.5.sp

/** A mark stands out by this much, so that its text, not its box, lines up with the text below. */
internal val MARK_PADDING = 7.dp

/** From the card's edge to its text. A chip's box is nearer by its own padding, on the side and above alike. */
internal val CARD_PADDING = 16.dp

/** Between the lines under the marks, the same whether or not one says what went wrong. */
internal val LINE_GAP = 4.dp

@Composable
@ReadOnlyComposable
internal fun entryTitleStyle(): TextStyle = NetstatType.CardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp)

/** Everything that is not the title or the message, with digits of one width. */
@Composable
@ReadOnlyComposable
internal fun entryQuietStyle(): TextStyle =
    NetstatType.Body.copy(fontSize = 13.sp, color = NetstatColors.TextTertiary, fontFeatureSettings = "tnum")
