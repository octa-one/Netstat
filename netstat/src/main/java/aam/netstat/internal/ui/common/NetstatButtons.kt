package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Disabled fill / label of a filled action — the greyed "Apply and save" of 3p. */
private val DisabledFill = NetstatColors.Divider
private val DisabledLabel = Color(0xFFA9ACB6)

/**
 * The design's filled action button: 48dp tall, 16dp radius, accent fill, optional leading glyph.
 * Used for "Copy string" (3n), "Apply and save" (3o/3p) and the filters sheet's "Show N results".
 *
 * Disabled draws as a flat grey slab rather than a dimmed accent, because 3p leans on it: the
 * import is blocked and the button has to read as blocked, not as merely low-contrast.
 */
@Composable
internal fun NetstatFilledButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    radius: Dp = 16.dp,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(if (enabled) NetstatColors.Accent else DisabledFill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val content = if (enabled) Color.White else DisabledLabel
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        }
        Text(label, style = NetstatType.ScreenTitle.copy(fontSize = 14.5.sp, color = content))
    }
}

/** The quiet companion of [NetstatFilledButton] — "Apply once" / "Fix" (3o / 3p). */
@Composable
internal fun NetstatTonalButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    radius: Dp = 16.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(NetstatColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = NetstatType.ScreenTitle.copy(fontSize = 14.5.sp, color = NetstatColors.TextSecondary),
        )
    }
}

/** Square tonal button sitting beside a filled one — the share glyph of 3n. */
@Composable
internal fun NetstatTonalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    radius: Dp = 16.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(NetstatColors.Card)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = NetstatColors.TextSecondary,
            modifier = Modifier.size(19.dp),
        )
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ButtonsPreview() {
    NetstatTheme {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NetstatFilledButton("Copy string", onClick = {}, icon = Icons.Default.ContentCopy)
            NetstatFilledButton("Apply and save", onClick = {}, enabled = false)
            NetstatTonalButton("Fix", onClick = {})
        }
    }
}
