package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Trailing affordance of a [NetstatPill]. */
internal enum class PillTrailing { None, Chevron, Clear }

/** How far in from a pill's edge its label starts — the design writes `padding:0 15px`. */
private val PillInset = 15.dp

/**
 * The design's single selectable filter pill (44dp tall, radius 15): quick filter chips,
 * sheet choice chips and search suggestion pills are all this one shape. Selected = solid
 * accent with white label; unselected = card surface. [leadingIcon] renders before the label
 * (check mark on selected sheet chips, clock/magnifier on suggestion pills).
 *
 * [onTrailingClick] splits the pill in two the way the design draws it: the label reopens the
 * chip's menu ([onClick]) while the ✕ circle clears the selection. Without it the whole pill is
 * one target, which is what single-purpose chips want.
 *
 * A pill is a filter that is on or off ([toggle], the default): it reports [selected] to
 * accessibility, and that state is how a UI test tells the chip from a badge with the same word. A
 * pill that runs an action instead — a recent search, "Clear history" — passes `toggle = false` and
 * is a plain button; announcing it as "not selected" would describe a state it does not have.
 */
@Composable
internal fun NetstatPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: PillTrailing = PillTrailing.None,
    onTrailingClick: (() -> Unit)? = null,
    toggle: Boolean = true,
) {
    // A trailing glyph carries its own optical inset, so only a pill that ends in its label gets
    // the full [PillInset].
    val endPadding = when (trailing) {
        PillTrailing.Clear -> if (onTrailingClick != null) 3.dp else 7.dp
        PillTrailing.Chevron -> 6.dp
        PillTrailing.None -> PillInset
    }
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) NetstatColors.AccentFill else NetstatColors.Card)
            .then(if (toggle) Modifier.selectable(selected = selected, onClick = onClick) else Modifier.clickable(onClick = onClick))
            .padding(start = PillInset, end = endPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = label,
            style = if (selected) {
                NetstatType.Chip.copy(color = NetstatColors.OnAccentFill, letterSpacing = 0.03.em)
            } else {
                NetstatType.Chip.copy(fontSize = 12.5.sp, color = NetstatColors.TextSecondary)
            },
        )
        when (trailing) {
            PillTrailing.Chevron -> {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.ExpandMore, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(16.dp))
            }
            PillTrailing.Clear -> {
                Spacer(Modifier.width(if (onTrailingClick != null) 4.dp else 8.dp))
                // The circle stays 19dp as drawn, but its target spans the pill's full height
                // (plus 4dp either side) so clearing is not a pinpoint gesture.
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .then(
                            if (onTrailingClick != null) {
                                Modifier.clickable(onClick = onTrailingClick).padding(horizontal = 4.dp)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(NetstatColors.OnAccentFill.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = NetstatColors.OnAccentFill,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
            }
            PillTrailing.None -> {}
        }
    }
}

/** The check [NetstatPill] leads a selected choice chip with. */
@Composable
internal fun PillCheckIcon() {
    Icon(
        Icons.Default.Check,
        contentDescription = null,
        tint = NetstatColors.OnAccentFill,
        modifier = Modifier.size(14.dp),
    )
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatPillPreview() {
    NetstatTheme {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NetstatPill(
                "GET",
                selected = true,
                onClick = {},
                trailing = PillTrailing.Clear,
                onTrailingClick = {},
            )
            NetstatPill("Status", selected = false, onClick = {}, trailing = PillTrailing.Chevron)
            NetstatPill("2xx", selected = true, onClick = {}, leadingIcon = { PillCheckIcon() })
            NetstatPill(
                "users",
                selected = false,
                onClick = {},
                leadingIcon = {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(13.dp))
                },
            )
        }
    }
}
