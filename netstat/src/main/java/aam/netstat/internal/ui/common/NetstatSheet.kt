package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The design's bottom-sheet chrome, shared by the filters, export, saved-presets and
 * tag-picker sheets: 34x4 outline drag handle, 21sp title row with an optional count
 * [badge] and trailing [titleAction], the caller's [body] (apply `Modifier.weight(1f)`
 * plus scrolling inside for a tall sheet), and an optional pinned [footer] under a hairline.
 * [fillHeight] expands the sheet to 92% of the screen (the filters layout).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetstatSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    titleAction: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    fillHeight: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NetstatColors.SurfaceHigh,
        modifier = modifier,
        contentWindowInsets = SheetWindowInsets,
        dragHandle = {
            Box(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.Outline),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().sheetContent(fill = fillHeight),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            ) {
                Text(title, style = NetstatType.Wordmark.copy(fontSize = 21.sp))
                if (badge != null) {
                    Spacer(Modifier.width(9.dp))
                    Pill(badge, RoleColors(NetstatColors.OnAccentContainer, NetstatColors.AccentContainer))
                }
                Spacer(Modifier.weight(1f))
                titleAction?.invoke()
            }

            body()

            if (footer != null) {
                // Full-bleed: this bounds the sheet's footer, it does not separate two rows.
                CardHeaderDivider(color = NetstatColors.SheetDivider)
                Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 22.dp)) {
                    footer()
                }
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatSheetHeaderPreview() {
    // ModalBottomSheet can't render in a static preview; show the header + footer chrome inline.
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen)) {
            Box(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.Outline))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            ) {
                Text("Filters", style = NetstatType.Wordmark.copy(fontSize = 21.sp))
                Spacer(Modifier.width(9.dp))
                Pill("3", RoleColors(NetstatColors.OnAccentContainer, NetstatColors.AccentContainer))
                Spacer(Modifier.weight(1f))
                Text("Clear all", style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.Accent))
            }
            CardHeaderDivider(color = NetstatColors.SheetDivider)
        }
    }
}
