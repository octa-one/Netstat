package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * What the list header counts, which depends on what the list is currently showing.
 *
 * The unfiltered feed counts requests and errors (1b). A protocol filter re-counts in that
 * protocol's own terms — operations and the ones whose body carried errors (3c), streams and the
 * ones still running (3j). A scoped list counts the connection's own entries and names it
 * (3i frames, 3k messages, 3L events).
 *
 * @param trailing text after the separator dot — the socket's operation (3k) or a stream's
 *   "live · 34s" (3L, with [trailingLive] putting the liveness dot in front of it).
 */
internal data class ListStat(
    val count: Int,
    val noun: String,
    val glyph: ImageVector = Icons.AutoMirrored.Filled.ShowChart,
    val tone: Color = NetstatColors.ActivityPulse,
    val secondaryCount: Int? = null,
    val secondaryNoun: String? = null,
    val secondaryTone: Color = NetstatColors.Error,
    val trailing: String? = null,
    val trailingTone: Color = RolePalette.Green.content,
    val trailingLive: Boolean = false,
)

/** The 1b default: captured requests, with the failure count beside them once there is one. */
internal fun requestStat(requestCount: Int, errorCount: Int): ListStat = ListStat(
    count = requestCount,
    noun = "requests",
    secondaryCount = errorCount.takeIf { it > 0 },
    secondaryNoun = "errors",
)

/**
 * The transaction list's custom top area (design 1b): an activity-pulse glyph with a translucent
 * halo, the counts of [stat] and the overflow menu (3h). Desaturates to grey while capture is
 * [paused] (2p).
 */
@Composable
internal fun ListStatHeader(
    stat: ListStat,
    onExport: () -> Unit,
    onClearAll: () -> Unit,
    paused: Boolean = false,
    presetCount: Int = 0,
    onSavedPresets: () -> Unit = {},
    onTogglePause: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val glyphColor = if (paused) NetstatColors.TextFaint else stat.tone
        // Activity glyph with a 4dp translucent halo ring.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(glyphColor.copy(alpha = 0.16f))
                .padding(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(glyphColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    stat.glyph,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // 1i: with nothing captured the count reads faint rather than disappearing — the row
        // still has to carry the kebab (presets / export / pause / clear).
        val empty = stat.count == 0
        Text(
            text = stat.count.toString(),
            style = NetstatType.StatValue.copy(
                letterSpacing = (-0.02).em,
                color = when {
                    empty -> NetstatColors.TextFaint
                    paused -> NetstatColors.TextMuted
                    else -> NetstatColors.TextPrimary
                },
            ),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            stat.noun,
            style = NetstatType.BannerSubtitle.copy(
                fontSize = 12.5.sp,
                color = if (empty) NetstatColors.TextFaint else NetstatColors.TextMuted,
            ),
        )
        if (stat.secondaryCount != null && stat.secondaryNoun != null) {
            StatSeparator()
            Text(
                text = stat.secondaryCount.toString(),
                style = NetstatType.StatValue.copy(
                    fontSize = 16.sp,
                    letterSpacing = (-0.02).em,
                    color = stat.secondaryTone,
                ),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                stat.secondaryNoun,
                style = NetstatType.BannerSubtitle.copy(fontSize = 12.5.sp, color = stat.secondaryTone),
            )
        }
        stat.trailing?.let { trailing ->
            StatSeparator()
            if (stat.trailingLive) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(stat.trailingTone))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                trailing,
                style = NetstatType.BannerSubtitle.copy(fontSize = 12.5.sp, color = stat.trailingTone),
                maxLines = 1,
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
            // 3h: presets · export · divider · pause · destructive clear.
            NetstatMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuRowWithCount(
                    text = "Saved presets",
                    count = presetCount,
                    onClick = { menuOpen = false; onSavedPresets() },
                )
                NetstatMenuItem(
                    text = "Export",
                    icon = Icons.Default.Share,
                    onClick = { menuOpen = false; onExport() },
                )
                NetstatMenuDivider()
                NetstatMenuItem(
                    text = if (paused) "Resume capture" else "Pause capture",
                    icon = if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    onClick = { menuOpen = false; onTogglePause() },
                )
                NetstatMenuItem(
                    text = "Clear all",
                    icon = Icons.Default.Delete,
                    destructive = true,
                    onClick = { menuOpen = false; onClearAll() },
                )
            }
        }
    }
}

/** The 4dp dot that parts the header's counts. */
@Composable
private fun StatSeparator() {
    Spacer(Modifier.width(9.dp))
    Box(Modifier.size(4.dp).clip(CircleShape).background(NetstatColors.DotSeparator))
    Spacer(Modifier.width(9.dp))
}

/** A menu row with a trailing mono count ("Saved presets  3") — the 3h presets entry. */
@Composable
private fun MenuRowWithCount(text: String, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            Icons.Default.Bookmarks,
            contentDescription = null,
            tint = NetstatColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text,
            style = NetstatType.Hint.copy(fontSize = 15.sp, color = NetstatColors.TextPrimary),
            modifier = Modifier.weight(1f),
        )
        Text(count.toString(), style = NetstatType.Meta.copy(fontSize = 11.5.sp))
    }
}

/**
 * The expanded search state of 1h/1k/2v: a 12dp-inset elevated card holding the query field and,
 * while focused and empty, the strip of past searches. It is what the bottom-right
 * [aam.netstat.internal.ui.common.NetstatSearchFab] of 1b/2p/2q/3i opens into, so it composes only
 * while search is open and takes focus on the way in.
 *
 * Free text only. Saved filters used to sit in this strip too, and a card that both searched and
 * silently swapped the filter behind the list was two controls wearing one costume — they live in
 * the Saved sheet, which can name them and show what they match.
 */
@Composable
internal fun ListSearchCard(
    query: String,
    resultCount: Int?,
    focused: Boolean,
    recents: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onPickRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showSuggestions = focused && query.isEmpty() && recents.isNotEmpty()
    // The card is only composed while search is open, so this focuses the field the FAB just opened.
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp)
            .shadow(12.dp, NetstatShapes.Floating)
            .clip(NetstatShapes.Floating)
            .background(NetstatColors.Screen),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = NetstatColors.TextTertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            if (focused && query.isEmpty()) {
                // The accent caret bar of 1k's focused-empty state.
                Box(Modifier.width(2.dp).height(20.dp).background(NetstatColors.Accent))
                Spacer(Modifier.width(9.dp))
            }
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
                    .focusRequester(focusRequester)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search requests", style = NetstatType.Hint)
                        inner()
                    }
                },
            )
            // 1h puts the result count between the query and the close button; 1k, with nothing
            // typed yet, shows the button alone.
            if (query.isNotEmpty()) {
                resultCount?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(it.toString(), style = NetstatType.Meta.copy(fontSize = 12.sp))
                }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close search",
                    tint = NetstatColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        if (showSuggestions) {
            RecentSearchStrip(
                recents = recents,
                onPickRecent = onPickRecent,
                onClearRecents = onClearRecents,
            )
        }
    }
}

/**
 * Past searches as 44dp clock pills inside the search card (1k), closed by a "Clear history" pill.
 *
 * The clear pill rides at the end of the same scrolling row rather than sitting in the card's
 * chrome: it belongs to the strip, and with no recents there is no strip and nothing to clear.
 */
@Composable
private fun RecentSearchStrip(
    recents: List<String>,
    onPickRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        recents.forEach { recent ->
            NetstatPill(
                label = recent,
                selected = false,
                onClick = { onPickRecent(recent) },
                leadingIcon = {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        tint = NetstatColors.TextMuted,
                        modifier = Modifier.size(13.dp),
                    )
                },
            )
        }
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .width(1.dp)
                .height(20.dp)
                .background(NetstatColors.DividerStrong),
        )
        NetstatPill(
            label = "Clear history",
            selected = false,
            onClick = onClearRecents,
            leadingIcon = {
                Icon(
                    Icons.Default.Close,
                    contentDescription = null,
                    tint = NetstatColors.TextMuted,
                    modifier = Modifier.size(13.dp),
                )
            },
        )
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ListStatHeaderPreview() {
    NetstatTheme {
        Column {
            ListStatHeader(requestStat(128, 8), onExport = {}, onClearAll = {}, presetCount = 3)
            ListStatHeader(requestStat(0, 0), onExport = {}, onClearAll = {})
            ListStatHeader(requestStat(128, 8), onExport = {}, onClearAll = {}, paused = true)
            // 3i — scoped to a socket.
            ListStatHeader(
                ListStat(
                    count = 27,
                    noun = "frames",
                    glyph = Icons.Default.Link,
                    tone = RolePalette.Teal.content,
                    trailing = "orders",
                ),
                onExport = {},
                onClearAll = {},
            )
            // 3c — narrowed to GraphQL.
            ListStatHeader(
                ListStat(
                    count = 41,
                    noun = "operations",
                    tone = NetstatColors.ActivityPulse,
                    secondaryCount = 3,
                    secondaryNoun = "with errors",
                    secondaryTone = NetstatColors.Warning,
                ),
                onExport = {},
                onClearAll = {},
            )
            // 3L — scoped to a live stream.
            ListStatHeader(
                ListStat(
                    count = 128,
                    noun = "events",
                    glyph = Icons.Default.RssFeed,
                    tone = RolePalette.Amber.content,
                    trailing = "live · 34s",
                    trailingLive = true,
                ),
                onExport = {},
                onClearAll = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ListSearchCardPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen)) {
            ListSearchCard(
                query = "user",
                resultCount = 24,
                focused = false,
                recents = emptyList(),
                onQueryChange = {},
                onSubmit = {},
                onClose = {},
                onFocusChanged = {},
                onPickRecent = {},
                onClearRecents = {},
            )
            ListSearchCard(
                query = "",
                resultCount = null,
                focused = true,
                recents = listOf("user", "auth", "/checkout"),
                onQueryChange = {},
                onSubmit = {},
                onClose = {},
                onFocusChanged = {},
                onPickRecent = {},
                onClearRecents = {},
            )
        }
    }
}
