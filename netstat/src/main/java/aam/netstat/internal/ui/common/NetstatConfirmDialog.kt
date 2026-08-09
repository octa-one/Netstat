package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * The destructive confirmation of design 2q: a radius-26 card with a red glyph tile, a sentence
 * that names exactly what is about to be lost, and a filled red confirm button. Shared by
 * "Clear all" (list), the per-transaction delete (detail 2h) and the preset delete (2n) so no
 * irreversible action in the inspector is a single unconfirmed tap.
 */
@Composable
internal fun NetstatConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector = Icons.Default.Delete,
) {
    Dialog(onDismissRequest = onDismiss) {
        ConfirmCard(
            title = title,
            message = message,
            confirmLabel = confirmLabel,
            icon = icon,
            onConfirm = { onConfirm(); onDismiss() },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ConfirmCard(
    title: String,
    message: String,
    confirmLabel: String,
    icon: ImageVector,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(NetstatColors.Screen)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NetstatColors.ErrorContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = NetstatColors.Error, modifier = Modifier.size(22.dp))
        }
        Text(title, style = NetstatType.Wordmark.copy(fontSize = 21.sp))
        Text(message, style = NetstatType.Body.copy(fontSize = 14.sp, lineHeight = 21.sp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DialogButton(
                text = "Cancel",
                textColor = NetstatColors.Accent,
                background = Color.Transparent,
                onClick = onDismiss,
            )
            DialogButton(
                text = confirmLabel,
                textColor = Color.White,
                background = NetstatColors.Error,
                onClick = onConfirm,
            )
        }
    }
}

@Composable
private fun DialogButton(text: String, textColor: Color, background: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = if (background == Color.Transparent) 18.dp else 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = NetstatType.ScreenTitle.copy(fontSize = 14.sp, color = textColor))
    }
}

// --- Previews ---

// Dialog() renders in its own window, so the preview shows the card content directly.
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatConfirmDialogPreview() {
    NetstatTheme {
        Box(Modifier.padding(26.dp)) {
            ConfirmCard(
                title = "Clear all transactions?",
                message = "128 captured transactions and their stored bodies will be deleted from " +
                    "this device. Saved presets are kept.",
                confirmLabel = "Clear all",
                icon = Icons.Default.Delete,
                onConfirm = {},
                onDismiss = {},
            )
        }
    }
}
