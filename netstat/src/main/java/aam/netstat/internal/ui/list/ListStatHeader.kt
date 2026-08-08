package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The transaction list's custom top area (design screen 1b): an activity-pulse glyph
 * with a translucent red halo, live request/error counts, and an overflow action.
 * Search now lives in the persistent [BottomSearchBar]. Replaces the standard M3 top bar.
 */
@Composable
internal fun ListStatHeader(
    requestCount: Int,
    errorCount: Int,
    onExport: () -> Unit,
    onClearAll: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Activity glyph with a 4dp translucent-red halo ring.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(13.dp))
                .background(NetstatColors.ActivityPulse.copy(alpha = 0.16f))
                .padding(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(NetstatColors.ActivityPulse),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ShowChart,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = requestCount.toString(),
            style = NetstatType.StatValue.copy(letterSpacing = (-0.02).em),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            "requests",
            style = NetstatType.BannerSubtitle.copy(fontSize = 12.5.sp, color = NetstatColors.TextMuted),
        )
        if (errorCount > 0) {
            Spacer(Modifier.width(9.dp))
            Box(
                Modifier.size(4.dp).clip(CircleShape).background(Color(0xFFB4B7C1)),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = errorCount.toString(),
                style = NetstatType.StatValue.copy(
                    fontSize = 16.sp,
                    letterSpacing = (-0.02).em,
                    color = NetstatColors.Error,
                ),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                "errors",
                style = NetstatType.BannerSubtitle.copy(fontSize = 12.5.sp, color = NetstatColors.Error),
            )
        }
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "More",
                    tint = NetstatColors.TextSecondary,
                    modifier = Modifier.size(21.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Export") },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                    onClick = { menuOpen = false; onExport() },
                )
                DropdownMenuItem(
                    text = { Text("Clear all") },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    onClick = { menuOpen = false; onClearAll() },
                )
            }
        }
    }
}

/**
 * The persistent bottom search bar (design 1b collapsed / 1h active / 1k overlay): a pill
 * field with a leading magnifier, an accent focus ring while focused, an inline result
 * count, and a circular clear button.
 */
@Composable
internal fun BottomSearchBar(
    query: String,
    resultCount: Int?,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onClear: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(
        modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val pill = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(NetstatColors.Field)
                .then(
                    if (focused) Modifier.border(2.dp, NetstatColors.Accent, RoundedCornerShape(22.dp))
                    else Modifier,
                )
                .padding(horizontal = 14.dp)
            Row(modifier = pill, verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = Color(0xFF5A5D66),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(9.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = MonoFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = NetstatColors.TextPrimary,
                    ),
                    cursorBrush = SolidColor(NetstatColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged {
                            focused = it.isFocused
                            onFocusChanged(it.isFocused)
                        },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search requests",
                                    style = NetstatType.Hint,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    resultCount?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            it.toString(),
                            style = NetstatType.Meta,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClear),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear",
                            tint = Color(0xFF5A5D66),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ListStatHeaderPreview() {
    NetstatTheme { ListStatHeader(requestCount = 128, errorCount = 3, onExport = {}, onClearAll = {}) }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun BottomSearchBarPreview() {
    NetstatTheme {
        BottomSearchBar(
            query = "users",
            resultCount = 4,
            onQueryChange = {},
            onSubmit = {},
            onClear = {},
            onFocusChanged = {},
        )
    }
}
