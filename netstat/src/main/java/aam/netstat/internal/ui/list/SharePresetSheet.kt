package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatFilledButton
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.NetstatTonalIconButton
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design 3n — a preset as a line of text someone else can read.
 *
 * The string is shown in full rather than hidden behind a Copy button: half of its value is being
 * legible in the ticket it gets pasted into, and a reader who can see it can also edit it before
 * sharing. Copy is the primary action; the system share sheet sits beside it for the cases where
 * the destination is a chat rather than the clipboard.
 */
@Composable
internal fun SharePresetSheet(
    name: String,
    filter: FilterState,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val text = remember(name, filter) { filter.toPresetString(name) }

    NetstatSheet(title = "Share preset", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PresetIdentityCard(name, filter)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(NetstatShapes.Card)
                    .background(NetstatColors.Card)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Preset string".uppercase(), style = NetstatType.SectionLabel)
                Text(
                    text,
                    style = NetstatType.Value.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
                )
            }

            Text(
                "Readable on purpose — paste it into a ticket, edit it by hand, or hand it to " +
                    "Netstat.show() as a launch argument.",
                style = NetstatType.Body.copy(fontSize = 12.5.sp, lineHeight = 19.sp, color = NetstatColors.TextMuted),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetstatFilledButton(
                    label = "Copy string",
                    icon = Icons.Default.ContentCopy,
                    onClick = {
                        clipboard.setText(AnnotatedString(text))
                        onCopied("Preset string copied")
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                NetstatTonalIconButton(
                    icon = Icons.Default.Share,
                    contentDescription = "Share preset string",
                    onClick = {
                        sharePresetString(context, name, text)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** Name over the same descriptor the preset row shows, on the accent container (3n). */
@Composable
private fun PresetIdentityCard(name: String, filter: FilterState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.AccentContainer)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Default.FilterAlt,
            contentDescription = null,
            tint = NetstatColors.OnAccentContainer,
            modifier = Modifier.size(19.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(name, style = NetstatType.CardTitle)
            Text(
                filter.describe(),
                style = NetstatType.Meta.copy(fontSize = 11.5.sp, color = NetstatColors.OnAccentContainerMuted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun sharePresetString(context: Context, name: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Netstat preset · $name")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share preset"))
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SharePresetPreview() {
    // ModalBottomSheet can't render statically; the sheet's body is previewed on its own.
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val filter = FilterState(
                method = "POST",
                statusBuckets = setOf("4xx", "5xx"),
                includeTags = setOf("checkout"),
                minDuration = 500,
                host = "api.example.com",
            )
            PresetIdentityCard("Checkout debugging", filter)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(NetstatShapes.Card)
                    .background(NetstatColors.Card)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Preset string".uppercase(), style = NetstatType.SectionLabel)
                Text(
                    filter.toPresetString("Checkout debugging"),
                    style = NetstatType.Value.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetstatFilledButton(
                    label = "Copy string",
                    icon = Icons.Default.ContentCopy,
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
                NetstatTonalIconButton(Icons.Default.Share, "Share", onClick = {})
            }
        }
    }
}
