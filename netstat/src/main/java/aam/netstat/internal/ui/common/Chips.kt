package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.tagColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The chip of the app: mono bold text on a [RoleColors] container, one line. A badge, a count, a
 * status, a qualifier ("decoded") are all this; what differs is the role. The other chips in this
 * file are the ones that do something more: a toggle, a live dot, a tag's own colours.
 */
@Composable
internal fun Pill(
    text: String,
    role: RoleColors = RolePalette.Neutral,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 11.sp,
    horizontal: Dp = 8.dp,
    vertical: Dp = 3.dp,
    /** Struck through for a clause an import refused — 3p's "Rejected · ignored" chips. */
    textDecoration: TextDecoration? = null,
) {
    Text(
        text = text,
        style = NetstatType.Badge.copy(
            fontSize = fontSize,
            color = role.content,
            textDecoration = textDecoration,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(role.container)
            .padding(horizontal = horizontal, vertical = vertical),
    )
}

/** A tag, in the colours its name always gets ([tagColors]). Larger than a [Pill]: on its screen it can be removed. */
@Composable
internal fun TagChip(label: String, modifier: Modifier = Modifier) {
    Pill(label, tagColors(label), modifier, fontSize = 12.sp, horizontal = 11.dp, vertical = 5.dp)
}

/**
 * A tag on a list card: a faint outline and quiet text, no fill, so that it stays behind the coloured
 * chips. Lighter than a [Pill], and squarer, for the same reason.
 */
@Composable
internal fun OutlineChip(text: AnnotatedString, modifier: Modifier = Modifier) {
    val color = NetstatColors.TextMuted
    Text(
        text = text,
        style = NetstatType.Badge.copy(fontWeight = FontWeight.Medium, color = color),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Whether a frame's stored direction is outgoing. Older rows spelled it more than one way. */
internal fun isSentFrame(direction: String?): Boolean =
    direction?.lowercase() in setOf("sent", "send", "outgoing")

/** SENT/RECV beside a message screen's title. A list row says it with an arrow instead. */
@Composable
internal fun WsDirectionBadge(direction: String?, modifier: Modifier = Modifier) {
    Pill(if (isSentFrame(direction)) "SENT" else "RECV", wsDirectionColors(direction), modifier)
}

/** The blue content-type chip that labels a body ("application/json") — 1e/1f/2c–2g. */
@Composable
internal fun ContentTypePill(contentType: String, modifier: Modifier = Modifier) {
    Pill(contentType, RoleColors(NetstatColors.RequestBlue, NetstatColors.RequestBlueContainer), modifier)
}

/**
 * The mono toggle of the body toolbar: grey field when off, accent container when on. [height]
 * fixes it to the search bar's 34dp row (3d/3e), where [showCheck] also puts a check before the
 * label; left null it sizes to its padding, as the view toolbar wants.
 */
@Composable
internal fun TogglePill(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    fontSize: TextUnit = 11.5.sp,
    showCheck: Boolean = false,
    /** A small arrow after the text: a tap offers a choice rather than switching. */
    opensMenu: Boolean = false,
) {
    val checked = active && showCheck
    Row(
        modifier = modifier
            .let { if (height != null) it.height(height) else it }
            .clip(NetstatShapes.Chip)
            .background(if (active) NetstatColors.AccentContainer else NetstatColors.Field)
            .clickable(onClick = onClick)
            .padding(horizontal = if (checked) 12.dp else 13.dp, vertical = if (height == null) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (checked) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = NetstatColors.OnAccentContainer,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            fontFamily = MonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            color = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
        )
        if (opensMenu) {
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** [TogglePill] with a glyph for a label: "Wrap lines". */
@Composable
internal fun IconToggle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(NetstatShapes.Chip)
            .background(if (active) NetstatColors.AccentContainer else NetstatColors.Field)
            .toggleable(value = active, role = Role.Switch, onValueChange = { onClick() }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
            modifier = Modifier.size(17.dp),
        )
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ChipsPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("GET", methodColors("GET"))
                Pill("WS", methodColors("WS"))
                Pill("6")
                Pill("built-in", RolePalette.Muted)
                Pill("redacted", RolePalette.Warn)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagChip("checkout")
                OutlineChip(AnnotatedString("checkout"))
                ContentTypePill("application/json")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WsDirectionBadge("sent")
                WsDirectionBadge("received")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TogglePill("JSON", active = true, onClick = {})
                TogglePill("Raw", active = false, onClick = {})
                IconToggle(Icons.AutoMirrored.Filled.WrapText, "Wrap lines", active = true, onClick = {})
            }
        }
    }
}
