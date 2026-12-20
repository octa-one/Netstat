package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The way back to the newest rows, over a list scrolled away from them. It says how many arrived
 * meanwhile, which is what tells whether to go back.
 */
@Composable
internal fun ToTopPill(visible: Boolean, arrived: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { -it / 2 },
        // No slide: a tap brings the top of the list with it. It goes at once, or the count would
        // be seen falling back to "Top" on its way out.
        exit = fadeOut(animationSpec = snap()),
    ) {
        PillFace(arrived, onClick)
    }
}

@Composable
private fun PillFace(arrived: Int, onClick: () -> Unit) {
    // The padding inside the click makes the target 48 dp high around a 36 dp pill.
    Box(
        Modifier
            .clickable(interactionSource = null, indication = null, onClickLabel = "Scroll to top", role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(NetstatColors.AccentFill)
                .padding(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Default.ArrowUpward,
                contentDescription = null,
                tint = NetstatColors.OnAccentFill,
                modifier = Modifier.size(16.dp),
            )
            Text(
                if (arrived > 0) "${compactCount(arrived)} new" else "Top",
                style = NetstatType.Action.copy(fontSize = 13.sp, color = NetstatColors.OnAccentFill),
                maxLines = 1,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ToTopPillPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen).padding(12.dp)) {
            PillFace(arrived = 0, onClick = {})
            PillFace(arrived = 12, onClick = {})
            PillFace(arrived = 2_840, onClick = {})
        }
    }
}
