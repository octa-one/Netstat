package aam.netstat.internal.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The sizes of an [IconTile]; each keeps its own corner and glyph. */
internal enum class IconTileSize(val box: Dp, val corner: Dp, val glyph: Dp) {
    /** In a state banner, beside two short lines. */
    Banner(34.dp, 8.dp, 18.dp),

    /** At the start of a card that opens something. */
    Row(38.dp, 11.dp, 19.dp),

    /** On the one card that sums a screen up, or a dialog. */
    Hero(44.dp, 12.dp, 24.dp),
}

/** The rounded square with a glyph that starts a row or a banner. Decorative: the text beside it says what it is. */
@Composable
internal fun IconTile(
    icon: ImageVector,
    tint: Color,
    background: Color,
    modifier: Modifier = Modifier,
    size: IconTileSize = IconTileSize.Row,
) {
    Box(
        modifier = modifier.size(size.box).clip(RoundedCornerShape(size.corner)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size.glyph))
    }
}
