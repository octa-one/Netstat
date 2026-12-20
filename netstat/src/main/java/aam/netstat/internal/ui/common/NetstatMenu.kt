package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The design's popup menu container (2h/2m/3h): 236dp wide, screen surface, radius 14,
 * soft layered shadow, 6dp vertical padding. Anchor it exactly like a stock DropdownMenu
 * (inside a Box with the anchor) and fill it with [NetstatMenuItem]s / [NetstatMenuDivider]s.
 */
@Composable
internal fun NetstatMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.width(236.dp),
        shape = RoundedCornerShape(14.dp),
        containerColor = NetstatColors.SurfaceHigh,
        shadowElevation = 8.dp,
        content = content,
    )
}

/** One menu row: optional 20dp leading icon + 15sp Roboto label; [destructive] rows in Error. */
@Composable
internal fun NetstatMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val tint = when {
        !enabled -> NetstatColors.TextFaint
        destructive -> NetstatColors.Error
        else -> NetstatColors.TextSecondary
    }
    val labelColor = when {
        !enabled -> NetstatColors.TextFaint
        destructive -> NetstatColors.Error
        else -> NetstatColors.TextPrimary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            text,
            style = NetstatType.Hint.copy(fontSize = 15.sp, color = labelColor),
            modifier = Modifier.weight(1f),
        )
    }
}

/** Hairline between menu groups. */
@Composable
internal fun NetstatMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .height(1.dp)
            .background(NetstatColors.AppBarDivider),
    )
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatMenuItemsPreview() {
    NetstatTheme {
        Column(Modifier.width(236.dp).background(NetstatColors.Screen).padding(vertical = 6.dp)) {
            NetstatMenuItem("Export", onClick = {}, icon = Icons.Default.Share)
            NetstatMenuDivider()
            NetstatMenuItem("Clear all", onClick = {}, icon = Icons.Default.Delete, destructive = true)
        }
    }
}
