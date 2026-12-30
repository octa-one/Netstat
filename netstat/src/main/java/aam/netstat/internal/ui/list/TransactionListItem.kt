package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.ConnectionProtocol
import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.data.db.isShown
import aam.netstat.internal.data.db.payloadMatch
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.OutlineChip
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatElapsed
import aam.netstat.internal.ui.common.isSentFrame
import aam.netstat.internal.ui.detail.WsConnState
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/** To the second: the order of the rows says which came first, and a message's own screen has the rest. */
private val CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/**
 * One list card. Every kind of entry — a request, a GraphQL operation, a connection, one
 * of its messages — takes the same shape ([rowLook] fills it). Its type and its status in the top
 * corners, its title, and right under it what happened: an error, a payload. Last and quiet, where it
 * belongs: its address, its tags, and the time in the bottom corner.
 *
 * One left edge, one strong text, the title, and two filled chips of one size, the type and the status:
 * colour is for those and for what went wrong. Tags are only outlined. A text that may be long wraps rather than giving way to a short one.
 *
 * A long press opens [actions], when there are any.
 */
@Composable
internal fun TransactionListItem(
    summary: FeedRow,
    onClick: () -> Unit,
    searchQuery: String? = null,
    /** Why this row matched the search, when the card does not already show it (1h). */
    match: SearchMatch? = null,
    /** The list is already narrowed to this row's connection, which it then need not name (3k). */
    scoped: Boolean = false,
    /** What a long press offers — show only this connection, hide it, hide this kind of message. */
    actions: List<RowAction> = emptyList(),
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        TransactionCard(summary, onClick, searchQuery, match, scoped, onLongClick = if (actions.isNotEmpty()) {
            { menuOpen = true }
        } else {
            null
        })
        NetstatMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            actions.forEach { action ->
                NetstatMenuItem(
                    text = action.label,
                    icon = action.icon,
                    onClick = {
                        menuOpen = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** One entry of a row's long-press menu. */
internal class RowAction(val label: String, val icon: ImageVector?, val onClick: () -> Unit)

@Composable
private fun TransactionCard(
    summary: FeedRow,
    onClick: () -> Unit,
    searchQuery: String?,
    match: SearchMatch?,
    scoped: Boolean,
    onLongClick: (() -> Unit)?,
) {
    val hitTint = NetstatColors.SearchHighlight
    val look = remember(summary, scoped) { rowLook(summary, scoped) }
    val message = messageLine(look)
    val hit = when {
        searchQuery.isNullOrBlank() -> null
        summary.isFrame && look.titleIsSearched &&
            look.title.orEmpty().contains(searchQuery, ignoreCase = true) -> null
        summary.isFrame -> remember(summary.preview, look, searchQuery) {
            payloadMatch(summary.preview, message.text, searchQuery, MESSAGE_LINES)
        }
        // The card quotes an error's body itself.
        match?.field == "response body" && isShown(message.text, searchQuery, MESSAGE_LINES) -> null
        else -> match
    }

    NetstatCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = "More actions",
        contentPadding = PaddingValues(horizontal = CARD_PADDING, vertical = CARD_PADDING - MARK_PADDING),
    ) {
        // The two coloured marks hold the top corners on every card, whatever is under them. Each stands
        // out by its own padding, so its text, not its box, lines up with the text below.
        val untitled = look.title == null
        // The time ends the last quiet line. A card without one has it beside the title, or, untitled,
        // in the top row: a line of its own would leave it floating.
        val hasFooter = look.place.isNotEmpty() || look.tags.isNotEmpty()
        Row(verticalAlignment = Alignment.CenterVertically) {
            // First, so that it is noticed: it changes how the whole card is read. In the type of the
            // chips but without a box, which leaves the two filled ones the only ones.
            if (summary.mocked) {
                Text(
                    "MOCKED",
                    style = NetstatType.Badge.copy(fontSize = MARK_SIZE, color = NetstatColors.TextPrimary),
                    maxLines = 1,
                    // 8 dp from the chip, which stands that much further left than its place.
                    modifier = Modifier.padding(end = 8.dp + MARK_PADDING),
                )
            }
            Pill(
                look.type,
                if (look.typeTone == RowTone.Method) methodColors(look.type) else look.typeTone.colors(),
                fontSize = MARK_SIZE,
                // Scoped, it holds a message's kind, which a host may make any length.
                modifier = Modifier.offset(x = -MARK_PADDING).widthIn(max = 140.dp),
                horizontal = MARK_PADDING,
            )
            // 8 dp from the chip, which stands that much further left than its place.
            FactsText(summary, look, Modifier.weight(1f).padding(start = 8.dp - MARK_PADDING))
            if (untitled && !hasFooter) ClockText(summary, Modifier)
            StatusMark(summary, Modifier.padding(start = 12.dp))
        }
        look.title?.let { title ->
            Spacer(Modifier.height(8.dp))
            LineWithClock(summary, endsWithClock = !hasFooter) {
                Text(
                    text = highlightText(
                        AnnotatedString(title), searchQuery.takeIf { look.titleIsSearched }, hitTint,
                    ),
                    style = titleStyle().let {
                        if (look.titleMuted) it.copy(color = NetstatColors.TextTertiary) else it
                    },
                    // A path wraps rather than losing its end, which tells two requests to one API apart.
                    maxLines = TITLE_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = it,
                )
            }
        }
        // What happened, right under the title: on a busy connection it is all that differs.
        if (message.isNotEmpty()) {
            Spacer(Modifier.height(if (untitled) 8.dp else 4.dp))
            Text(
                text = highlightText(message, searchQuery, hitTint),
                style = NetstatType.Body.copy(
                    fontSize = 13.5.sp, lineHeight = 19.sp, color = NetstatColors.TextPrimary,
                ),
                maxLines = MESSAGE_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        hit?.let {
            Spacer(Modifier.height(6.dp))
            SearchMatchLine(it, searchQuery, hitTint)
        }
        if (!hasFooter) return@NetstatCard
        Spacer(Modifier.height(if (message.isEmpty() && hit == null) 2.dp else 8.dp))
        if (look.place.isNotEmpty()) {
            // A message is never found by its connection's address, so nothing is marked there.
            FooterLine(summary, look.place, searchQuery.takeIf { !summary.isFrame }, endsWithClock = look.tags.isEmpty())
        }
        if (look.tags.isNotEmpty()) {
            // Clear of the address: its box is nearer to it than its text is.
            Spacer(Modifier.height(if (look.place.isEmpty()) 5.dp else 9.dp))
            TagLine(summary, look.tags, searchQuery)
        }
    }
}

@Composable
private fun FooterLine(summary: FeedRow, text: String, searchQuery: String?, endsWithClock: Boolean) {
    LineWithClock(summary, endsWithClock) {
        Text(
            text = highlightText(AnnotatedString(text), searchQuery, NetstatColors.SearchHighlight),
            style = quietStyle(),
            maxLines = FOOTER_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = it,
        )
    }
}

/** The tags, on as many lines as they take, and the time beside the last one. */
@Composable
private fun TagLine(summary: FeedRow, tags: List<String>, searchQuery: String?) {
    LineWithClock(summary, endsWithClock = true) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = it,
        ) {
            tags.forEach { tag ->
                OutlineChip(highlightText(AnnotatedString(tag), searchQuery, NetstatColors.SearchHighlight))
            }
        }
    }
}

/** A line that can end with the time, on the baseline of the text's last line; the text wraps beside it. */
@Composable
private fun LineWithClock(summary: FeedRow, endsWithClock: Boolean, text: @Composable (Modifier) -> Unit) {
    Row {
        text(Modifier.weight(1f).alignBy(LastBaseline))
        if (endsWithClock) ClockText(summary, Modifier.padding(start = 12.dp).alignBy(LastBaseline))
    }
}

@Composable
private fun ClockText(summary: FeedRow, modifier: Modifier) {
    Text(
        CLOCK_FORMAT.format(Instant.ofEpochMilli(summary.timestamp)),
        style = quietStyle(),
        maxLines = 1,
        modifier = modifier,
    )
}

/** Enough for any path but the longest, on the narrowest phone. */
private const val TITLE_LINES = 3

/** An address beside the time has little room on a narrow phone, so it takes a second line. */
private const val FOOTER_LINES = 2

/** The type and the status are one kind of chip, so the two corners balance. */
private val MARK_SIZE = 11.5.sp
private val MARK_PADDING = 7.dp

/** From the card's edge to its text. A chip's box is nearer by its own padding, on the side and above alike. */
private val CARD_PADDING = 16.dp

/** The empty margin inside the arrow's own box. */
private val ARROW_INSET = 3.dp

/** Two lines: enough to tell two messages apart. */
private const val MESSAGE_LINES = 2

/** What went wrong, coloured, then what a message carried, its field names quiet. Empty for neither. */
@Composable
@ReadOnlyComposable
private fun messageLine(look: RowLook): AnnotatedString {
    val alertColor = look.alertTone.colors().content
    val quiet = SpanStyle(color = NetstatColors.TextTertiary)
    return buildAnnotatedString {
        look.alert?.let { withStyle(SpanStyle(color = alertColor)) { append(it) } }
        if (look.alert != null && look.payload != null) append(" · ")
        look.payload?.let { payload ->
            val start = length
            append(payload.text)
            if (look.titleMuted) {
                addStyle(quiet, start, length)
            } else {
                payload.names.forEach { addStyle(quiet, start + it.first, start + it.last + 1) }
            }
        }
    }
}

/**
 * What follows the type; for a connection also its age, `34s open` while it is live and
 * `6m 02s` once it ended, and for a call without an answer how long it has waited. The clock ticks in here, so a live row does not lay out the whole card
 * every second.
 */
@Composable
private fun FactsText(summary: FeedRow, look: RowLook, modifier: Modifier) {
    Text(
        listOfNotNull(look.facts.ifEmpty { null }, age(summary)).joinToString(" · "),
        style = quietStyle(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun age(summary: FeedRow): String? {
    if (!summary.isLiveConnection && !summary.isPending) {
        val closedAt = summary.closedAt?.takeIf { summary.isConnection } ?: return null
        return formatDuration((closedAt - summary.timestamp).coerceAtLeast(0L))
    }
    var now by remember(summary.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(summary.id) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val elapsed = formatElapsed((now - summary.timestamp).coerceAtLeast(0L))
    return if (summary.isPending) elapsed else "$elapsed open"
}

@Composable
@ReadOnlyComposable
private fun titleStyle(): TextStyle = NetstatType.CardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp)

/** Everything that is not the title or the message, with digits of one width. */
@Composable
@ReadOnlyComposable
private fun quietStyle(): TextStyle =
    NetstatType.Body.copy(fontSize = 13.sp, color = NetstatColors.TextTertiary, fontFeatureSettings = "tnum")

@Composable
@ReadOnlyComposable
private fun RowTone.colors(): RoleColors = when (this) {
    RowTone.Teal -> RolePalette.Teal
    RowTone.Purple -> RolePalette.Purple
    RowTone.Warn -> RoleColors(NetstatColors.Warning, RolePalette.Warn.container)
    RowTone.Error -> RoleColors(NetstatColors.Error, NetstatColors.ErrorRowBg)
    RowTone.Method, RowTone.Neutral -> RolePalette.Neutral
}

/** The right-hand mark of a row: a status code, a connection's state, or which way a message went. */
@Composable
private fun StatusMark(summary: FeedRow, modifier: Modifier) {
    if (summary.isFrame) {
        val sent = isSentFrame(summary.status)
        Icon(
            if (sent) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
            contentDescription = if (sent) "Sent" else "Received",
            tint = wsDirectionColors(summary.status).content,
            // Grows with the text it stands beside.
            modifier = modifier.offset(x = ARROW_INSET).size(with(LocalDensity.current) { 18.sp.toDp() }),
        )
        return
    }
    val quiet = RolePalette.Neutral
    val (text, role) = when {
        summary.status == "failed" || (summary.isConnection && summary.socketState == WsConnState.Failed) ->
            "Failed" to statusColors(null, "failed")
        summary.isConnection && summary.socketState == WsConnState.Connecting -> "Connecting" to quiet
        summary.isLiveConnection -> "Live" to RolePalette.Green
        // Also closed at startup because the process died: it never ended, the capture stopped.
        summary.status == "interrupted" && summary.statusCode == null -> "Interrupted" to quiet
        summary.isConnection -> "Closed" to quiet
        summary.status == "in_progress" || summary.statusCode == null -> "Pending" to quiet
        // A GraphQL 200 whose body carried errors is not a success (3c/3f).
        (summary.gqlErrorCount ?: 0) > 0 && summary.statusCode < 400 -> summary.statusCode.toString() to RolePalette.Warn
        else -> summary.statusCode.toString() to statusColors(summary.statusCode, summary.status)
    }
    Pill(text, role, fontSize = MARK_SIZE, modifier = modifier.offset(x = MARK_PADDING), horizontal = MARK_PADDING)
}

/** Display name of the connection a row belongs to — the last path segment, else the host. */
internal fun connectionName(summary: FeedRow): String =
    connectionName(summary.path, summary.host)

/** "in response body · …the hit…" — where a search result matched, when its card does not show it (1h). */
@Composable
private fun SearchMatchLine(match: SearchMatch, searchQuery: String?, hitTint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Names the field before quoting it: the hit is somewhere the card never shows, and
        // without saying where, a highlighted fragment out of nowhere reads as a bug.
        Pill("in ${match.field}", RolePalette.Muted)
        Text(
            text = highlightText(AnnotatedString(match.excerpt), searchQuery, hitTint),
            style = NetstatType.Meta.copy(fontSize = 11.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // The label is fixed width and the quote is not: the quote gives way.
            modifier = Modifier.weight(1f),
        )
    }
}

/** Same rule off a transaction's request, for callers that hold a detail rather than a summary. */
internal fun connectionName(path: String?, host: String?): String =
    path?.trim('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: host
        ?: "socket"

private fun highlightText(text: AnnotatedString, query: String?, highlight: Color): AnnotatedString {
    if (query.isNullOrBlank() || text.isBlank()) return text
    return buildAnnotatedString {
        append(text)
        val lowerText = text.text.lowercase()
        val lowerQuery = query.lowercase()
        var start = 0
        while (true) {
            val index = lowerText.indexOf(lowerQuery, start)
            if (index < 0) break
            addStyle(
                SpanStyle(background = highlight),
                index,
                index + query.length,
            )
            start = index + query.length
        }
    }
}

// --- Previews ---

internal object ListPreviewData {
    val get200 = FeedRow(
        id = 1, type = EntryType.HTTP, timestamp = 1712400000000L, status = "complete",
        method = "GET", url = "https://api.example.com/api/v2/feed", host = "api.example.com",
        path = "/api/v2/feed", statusCode = 200, requestSize = 320L, responseSize = 24_600L,
        durationMs = 142L, contentType = "application/json", tags = null,
        errorType = null, errorMessage = null,
    )
    val post500 = get200.copy(
        id = 2, method = "POST", path = "/api/v2/checkout", statusCode = 500,
        status = "error", responseSize = 512L, durationMs = 1240L, tags = "checkout,write",
        errorBody = """{"code":17,"message":"Payment provider timed out"}""",
    )
    val failed = get200.copy(
        id = 3, method = "GET", path = "/api/v2/profile", statusCode = null, status = "failed",
        durationMs = null, errorType = "SocketTimeoutException", errorMessage = "timeout",
    )
    val frame = FeedRow(
        id = 4, parentId = 40L, type = EntryType.MESSAGE, timestamp = 1712400000000L,
        protocol = ConnectionProtocol.WEBSOCKET,
        status = "received", subtype = "text", preview = "{\"event\":\"order.update\"}",
        size = 112L, host = "api.example.com", path = "/ws/orders", method = "GET",
    )
    val closeFrame = frame.copy(
        id = 5, subtype = "close", preview = null, closeCode = 1006,
    )

    val gqlQuery = get200.copy(
        id = 6, method = "POST", path = "/graphql", responseSize = 24_300L,
        kind = TransactionKind.GRAPHQL, opType = "query", opName = "FeedItems", gqlErrorCount = 0,
    )
    val gqlMutation = gqlQuery.copy(
        id = 7, opType = "mutation", opName = "SignIn", responseSize = 1_200L, durationMs = 88L,
        gqlErrorCount = 2, gqlErrorCode = "UNAUTHENTICATED",
    )
    val gqlSubscription = frame.copy(
        id = 8, path = "/graphql-ws", preview = "{\"data\":{\"orderUpdates\":{\"id\":\"8842\"}}}",
        kind = TransactionKind.GRAPHQL_WS, label = "next", name = "OrderUpdates",
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionListItem(ListPreviewData.get200, onClick = {})
            TransactionListItem(ListPreviewData.post500, onClick = {})
            TransactionListItem(ListPreviewData.failed, onClick = {})
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemWebSocketPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionListItem(ListPreviewData.frame, onClick = {})
            TransactionListItem(
                ListPreviewData.closeFrame,
                onClick = {},
            )
        }
    }
}

/** 3c — GraphQL operations in the feed, including a 200 that is not a success. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemGraphQlPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionListItem(ListPreviewData.gqlQuery, onClick = {})
            TransactionListItem(ListPreviewData.gqlMutation, onClick = {})
            TransactionListItem(ListPreviewData.gqlSubscription, onClick = {})
            TransactionListItem(ListPreviewData.gqlSubscription, onClick = {}, scoped = true)
        }
    }
}

/** Calls a mock rule answered or failed, next to one that reached the server. */
@Composable
private fun MockedRows(dark: Boolean) {
    NetstatTheme(darkTheme = dark) {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionListItem(ListPreviewData.get200, onClick = {})
            TransactionListItem(ListPreviewData.get200.copy(mocked = true), onClick = {})
            TransactionListItem(ListPreviewData.post500.copy(mocked = true), onClick = {})
            TransactionListItem(ListPreviewData.failed.copy(mocked = true), onClick = {})
            TransactionListItem(ListPreviewData.gqlMutation.copy(mocked = true), onClick = {})
        }
    }
}

@Preview(name = "Mocked · light", widthDp = 320)
@Composable
private fun TransactionListItemMockedPreview() = MockedRows(dark = false)

@Preview(name = "Mocked · dark", widthDp = 320)
@Composable
private fun TransactionListItemMockedDarkPreview() = MockedRows(dark = true)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemSearchPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // A hit the card shows by itself — the path carries it, so no label.
            TransactionListItem(
                ListPreviewData.get200.copy(path = "/api/v2/users/8842"),
                onClick = {},
                searchQuery = "8842",
            )
            // Hits the card cannot show, each naming its field.
            TransactionListItem(
                ListPreviewData.get200.copy(path = "/api/v2/users/8842"),
                onClick = {},
                searchQuery = "user",
                match = SearchMatch("response body", "…{\"user\":{\"name\":\"Ada\",\"role\":\"admin\"}…"),
            )
            TransactionListItem(
                ListPreviewData.post500,
                onClick = {},
                searchQuery = "bearer",
                match = SearchMatch("request header", "authorization: Bearer eyJhbGciOiJIUzI1NiIs…"),
            )
        }
    }
}
