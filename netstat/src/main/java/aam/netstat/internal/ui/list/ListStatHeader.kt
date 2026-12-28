package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.common.NetstatSearchBar
import aam.netstat.internal.ui.theme.NetstatColors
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TheaterComedy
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * What the list header counts, which depends on what the list is currently showing.
 *
 * The unfiltered feed counts requests and errors (1b). A protocol filter re-counts in that
 * protocol's own terms — operations and the ones whose body carried errors (3c). A scoped
 * list counts the connection's own entries and names it (3i frames, 3k messages).
 *
 * @param trailing text after the separator dot — the messages between the requests, or the
 *   connection the list is scoped to.
 */
internal data class ListStat(
    val count: Int,
    val noun: String,
    val secondaryCount: Int? = null,
    val secondaryNoun: String? = null,
    /** The tones: null takes the default of the role — the header resolves it, since a token cannot
     *  be a default here: this is built outside a composition. */
    val secondaryTone: Color? = null,
    val trailing: String? = null,
    /** [trailing] for a narrow header, when it can be said shorter. A name cannot; it is ellipsised. */
    val trailingShort: String? = null,
    val trailingTone: Color? = null,
)

/**
 * The 1b default: captured requests, with the failure count beside them once there is one, and the
 * messages the timeline interleaves with them. Those are counted apart rather than folded
 * into the requests: "8 requests" next to forty socket messages has to keep meaning eight requests,
 * and leaving them out made a feed of mostly messages look like it held eight rows.
 *
 * [messageTone] is passed in because this is built outside a composition.
 */
internal fun requestStat(
    requestCount: Int,
    errorCount: Int,
    messageCount: Int = 0,
    messageTone: Color? = null,
): ListStat = ListStat(
    count = requestCount,
    noun = if (requestCount == 1) "request" else "requests",
    secondaryCount = errorCount.takeIf { it > 0 },
    secondaryNoun = if (errorCount == 1) "error" else "errors",
    trailing = messageCount.takeIf { it > 0 }?.let { if (it == 1) "1 message" else "${compactCount(it)} messages" },
    trailingShort = messageCount.takeIf { it > 0 }?.let { "${compactCount(it)} msg" },
    trailingTone = messageTone,
)

/** "812", "2.8k", "14k", "1.2M": rounded down, so it never claims more than there is. */
internal fun compactCount(count: Int): String {
    fun scaled(unit: Int, suffix: String): String {
        val whole = count / unit
        val tenth = count % unit / (unit / 10)
        return if (whole >= 10 || tenth == 0) "$whole$suffix" else "$whole.$tenth$suffix"
    }
    return when {
        count < 1_000 -> count.toString()
        count < 1_000_000 -> scaled(1_000, "k")
        else -> scaled(1_000_000, "M")
    }
}

/** The header's nouns where the whole word does not fit; one that has no short form keeps its own. */
internal fun shortNoun(noun: String): String = when (noun) {
    "request", "requests" -> "req"
    "error", "errors", "with errors" -> "err"
    "message", "messages" -> "msg"
    "operation", "operations" -> "ops"
    "received" -> "recv"
    else -> noun
}

/**
 * The transaction list's custom top area (design 1b): the live [TrafficBars], the
 * counts of [stat] and the overflow menu (3h). The menu always has its place: the counts take what
 * is left beside it, and are said shorter when that is not enough. Desaturates to grey while capture is [paused] (2p).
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
    /** Null when the host app did not allow mocking: then there is no such entry. */
    onMocks: (() -> Unit)? = null,
    mockCount: Int = 0,
    /** What [TrafficBars] counts arrivals by. */
    newestEntryId: Flow<Long> = emptyFlow(),
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrafficBars(newestEntryId, paused)
        Spacer(Modifier.width(10.dp))
        StatCounts(stat, paused, Modifier.weight(1f))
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
                    icon = Icons.Default.Bookmarks,
                    count = presetCount,
                    onClick = { menuOpen = false; onSavedPresets() },
                )
                if (onMocks != null) {
                    MenuRowWithCount(
                        text = "Mocks",
                        icon = Icons.Default.TheaterComedy,
                        count = mockCount,
                        onClick = { menuOpen = false; onMocks() },
                    )
                }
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

/**
 * The counts, in the longest wording that fits: whole words, short ones, then without what comes
 * last. At a large font on a small phone even that can be too wide, and the end is ellipsised.
 */
@Composable
private fun StatCounts(stat: ListStat, paused: Boolean, modifier: Modifier = Modifier) {
    val spoken = listOfNotNull(
        "${stat.count} ${stat.noun}",
        stat.secondaryCount?.let { "$it ${stat.secondaryNoun.orEmpty()}" },
        stat.trailing,
    ).joinToString(", ")
    val wordings = buildList<@Composable () -> Unit> {
        add { StatWording(stat, paused) }
        add { StatWording(stat, paused, short = true) }
        // A name is worth more cut than gone; a third count is not worth cutting the others for.
        if (stat.trailingShort != null) add { StatWording(stat, paused, short = true, trailing = false) }
    }
    SubcomposeLayout(modifier.clearAndSetSemantics { contentDescription = spoken }) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        var chosen: Placeable? = null
        for ((index, wording) in wordings.withIndex()) {
            val measurable = subcompose(index, wording).single()
            val fits = index == wordings.lastIndex ||
                measurable.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth
            if (fits) {
                chosen = measurable.measure(loose)
                break
            }
        }
        val placeable = checkNotNull(chosen)
        layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
    }
}

@Composable
private fun StatWording(stat: ListStat, paused: Boolean, short: Boolean = false, trailing: Boolean = true) {
    val noun = { word: String -> if (short) shortNoun(word) else word }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // 1i: with nothing captured the count reads faint rather than disappearing — the row
        // still has to carry the kebab (presets / export / pause / clear).
        val empty = stat.count == 0
        Text(
            text = compactCount(stat.count),
            maxLines = 1,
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
            noun(stat.noun),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = NetstatType.BannerSubtitle.copy(
                fontSize = 12.5.sp,
                color = if (empty) NetstatColors.TextFaint else NetstatColors.TextMuted,
            ),
        )
        if (stat.secondaryCount != null && stat.secondaryNoun != null) {
            StatSeparator()
            Text(
                text = compactCount(stat.secondaryCount),
                maxLines = 1,
                style = NetstatType.StatValue.copy(
                    fontSize = 16.sp,
                    letterSpacing = (-0.02).em,
                    color = stat.secondaryTone ?: NetstatColors.Error,
                ),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                noun(stat.secondaryNoun),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = NetstatType.BannerSubtitle.copy(
                    fontSize = 12.5.sp,
                    color = stat.secondaryTone ?: NetstatColors.Error,
                ),
            )
        }
        if (stat.trailing != null && trailing) {
            val trailingTone = stat.trailingTone ?: RolePalette.Green.content
            StatSeparator()
            Text(
                stat.trailingShort?.takeIf { short } ?: stat.trailing,
                style = NetstatType.BannerSubtitle.copy(fontSize = 12.5.sp, color = trailingTone),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
private fun MenuRowWithCount(text: String, icon: ImageVector, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            icon,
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
 * search layer of 1b/2p/2q/3i opens into, so it composes only while search is open and takes focus
 * on the way in.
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
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val showSuggestions = focused && query.isEmpty() && recents.isNotEmpty()
    NetstatSearchBar(
        query = query,
        onQueryChange = onQueryChange,
        placeholder = "Search requests",
        onClose = onClose,
        focusRequester = focusRequester,
        modifier = modifier,
        onSubmit = onSubmit,
        onFocusChanged = onFocusChanged,
        trailing = {
            // 1h puts the result count between the query and the close button; 1k, with nothing
            // typed yet, shows the button alone.
            if (query.isNotEmpty()) {
                resultCount?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(it.toString(), style = NetstatType.Meta.copy(fontSize = 12.sp))
                }
            }
        },
        footer = {
            if (showSuggestions) RecentSearchStrip(
                recents = recents,
                onPickRecent = onPickRecent,
                onClearRecents = onClearRecents,
            )
        },
    )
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
                toggle = false,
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
            toggle = false,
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
            ListStatHeader(requestStat(128, 8, 42, NetstatColors.TextMuted), onExport = {}, onClearAll = {}, presetCount = 3)
            ListStatHeader(requestStat(0, 0), onExport = {}, onClearAll = {})
            ListStatHeader(requestStat(128, 8), onExport = {}, onClearAll = {}, paused = true)
            // 3i — scoped to a socket.
            ListStatHeader(
                ListStat(
                    count = 27,
                    noun = "frames",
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
                    secondaryCount = 3,
                    secondaryNoun = "with errors",
                    secondaryTone = NetstatColors.Warning,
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
        val firstFocusRequester = remember { FocusRequester() }
        val secondFocusRequester = remember { FocusRequester() }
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
                focusRequester = firstFocusRequester,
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
                focusRequester = secondFocusRequester,
            )
        }
    }
}
