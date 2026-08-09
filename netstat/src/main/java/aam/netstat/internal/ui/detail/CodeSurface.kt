package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Line-number gutter metrics shared by every code view (JSON, raw, XML per design 2e). */
internal val CodeGutterWidth: Dp = 34.dp
internal val CodeGutterGap: Dp = 12.dp

/**
 * The #FBFBFE code surface with a 1px top divider and 10dp of vertical padding around
 * [content] (design 1e/1f) — the frame every body renderer sits in.
 */
@Composable
internal fun CodeSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Box(Modifier.fillMaxSize().padding(vertical = 10.dp)) {
            content()
        }
    }
}

/**
 * One code line: the fixed 34dp end-aligned line-number gutter (selection-disabled,
 * 24sp line height so it tracks the code rows), then [content]. Row tints / click
 * handling go on [modifier].
 */
@Composable
internal fun CodeRow(gutter: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().then(modifier)) {
        DisableSelection {
            Text(
                text = gutter,
                // LineNumber preset omits lineHeight; keep 24.sp so the gutter aligns with code rows.
                style = NetstatType.LineNumber.copy(lineHeight = 24.sp),
                textAlign = TextAlign.End,
                modifier = Modifier.width(CodeGutterWidth).padding(end = CodeGutterGap),
            )
        }
        content()
    }
}
