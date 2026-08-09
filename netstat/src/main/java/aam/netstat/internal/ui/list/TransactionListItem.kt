package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.EntryType
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.ui.common.CardNoticeStrip
import aam.netstat.internal.ui.common.CountChip
import aam.netstat.internal.ui.common.DotPill
import aam.netstat.internal.ui.common.KeyBadge
import aam.netstat.internal.ui.common.MethodBadge
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StatusBadge
import aam.netstat.internal.ui.common.TagChip
import aam.netstat.internal.ui.common.WsDirectionBadge
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatElapsed
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.detail.wsCloseCodeMeaning
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/** Events of one stream arrive milliseconds apart (3L), so their rows carry the sub-second. */
private val CLOCK_MS_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

/**
 * One list card (design 1b): four stacked rows — badge/title/status, a mono secondary line, the
 * `size · duration · time` meta line, and tags — with a notice strip appended when the row has
 * something more to say.
 *
 * The same anatomy carries five kinds of row, differing only in what fills each slot: plain HTTP
 * (1b), a GraphQL operation (3c), a server-sent-events stream (3j), a WebSocket frame — bare or
 * read as a graphql-ws message (3k) — and one event of a scoped stream (3L). [rowLook] is where
 * that mapping lives; everything below it is shared.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionListItem(
    summary: FeedRow,
    onClick: () -> Unit,
    searchQuery: String? = null,
    /** Why this row matched the search, when the card does not already show it (1h). */
    match: SearchMatch? = null,
    /** Scopes the list to this row's connection: (id, display name, is it a stream). */
    onScopeClick: ((Long, String, Boolean) -> Unit)? = null,
    /**
     * The list is already narrowed to this row's connection (3k / 3L). A frame in the mixed feed
     * has to say it is a WebSocket first; scoped to that socket, the transport is a given and the
     * chip is better spent on the message type.
     */
    scoped: Boolean = false,
) {
    val isClose = summary.isCloseFrame
    val look = remember(summary, scoped) { rowLook(summary, scoped) }
    val isFailed = summary.status == "failed"
    val searchActive = !searchQuery.isNullOrBlank()

    NetstatCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Row 1 — badge, title, status / direction
        Row(verticalAlignment = Alignment.CenterVertically) {
            val role = look.badgeRole
            if (role != null) {
                Pill(look.badge, role, fontSize = 11.sp, radius = 8.dp)
            } else {
                MethodBadge(look.badge)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = highlightText(look.title, searchQuery),
                style = if (look.titleMuted) {
                    NetstatType.CardTitle.copy(color = NetstatColors.TextTertiary)
                } else {
                    NetstatType.CardTitle
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TrailingMark(summary)
        }

        // Row 2 — the mono secondary line: the host, or the payload of a frame / event
        if (look.secondary.isNotBlank()) {
            Spacer(Modifier.height(7.dp))
            Text(
                text = highlightText(AnnotatedString(look.secondary), searchQuery),
                style = NetstatType.Value.copy(
                    fontSize = 12.5.sp,
                    color = if (look.titleMuted) NetstatColors.TextMuted else NetstatColors.TextTertiary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Row 3 — where the search matched (1h), or the size · duration · time meta line
        if (searchActive && match != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                // Names the field before quoting it: the hit is somewhere the card never shows,
                // and without saying where, a highlighted fragment out of nowhere reads as a bug.
                KeyBadge("in ${match.field}", tone = RolePalette.Muted)
                Text(
                    text = highlightText(AnnotatedString(match.excerpt), searchQuery),
                    style = NetstatType.Meta.copy(fontSize = 11.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The label is fixed width and the quote is not: the quote gives way.
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Spacer(Modifier.height(7.dp))
            MetaLine(summary)
        }

        // Row 4 — the connection chip (sub-entries), the qualifier chip, and tags
        val tags = summary.tagList()
        // Scoped, the filter row already names the connection — repeating it on every row would
        // cost a line each and say nothing (3k/3L).
        val showConnectionChip = !scoped && (summary.isFrame || summary.isStreamEvent)
        if (showConnectionChip || look.trailingChip != null || tags.isNotEmpty() || summary.gqlPersisted) {
            Spacer(Modifier.height(7.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showConnectionChip) {
                    val name = connectionName(summary)
                    ConnectionChip(
                        label = name,
                        isStream = summary.isStreamEvent,
                        onClick = onScopeClick?.let { click ->
                            summary.parentId?.let { parent ->
                                { click(parent, name, summary.isStreamEvent) }
                            }
                        },
                    )
                    // Closed connections carry a neutral "14 frames · 2m 41s" lifetime chip.
                    summary.connectionSummary()?.let { CountChip(it) }
                }
                // In the mixed feed the badge slot went to the transport, so what the entry is —
                // a graphql-ws message type, an SSE comment or retry — rides here (3c/3j).
                look.trailingChip?.let { text -> KeyBadge(text, tone = look.trailingChipRole, mono = true) }
                // Only the hash reached the wire, so there is no document to open (3c).
                if (summary.gqlPersisted) TagChip("persisted", compact = true)
                tags.take(3).forEach { tag -> TagChip(tag, compact = true) }
            }
        }

        // Notice strip: a transport failure (1b), or a 200 whose GraphQL body carried errors (3c).
        val gqlErrors = summary.gqlErrorCount ?: 0
        when {
            isFailed -> {
                Spacer(Modifier.height(9.dp))
                CardNoticeStrip(
                    text = summary.errorType ?: summary.errorMessage ?: "Request failed",
                    icon = Icons.Default.Warning,
                    role = RoleColors(NetstatColors.Error, NetstatColors.ErrorRowBg),
                )
            }
            gqlErrors > 0 -> {
                Spacer(Modifier.height(9.dp))
                CardNoticeStrip(
                    text = listOfNotNull(
                        if (gqlErrors == 1) "1 error" else "$gqlErrors errors",
                        summary.gqlErrorCode,
                    ).joinToString(" · "),
                    icon = Icons.Default.Warning,
                    role = RoleColors(NetstatColors.Warning, NetstatColors.WarningRowBg),
                )
            }
        }
    }
}

/** What fills the badge / title / secondary slots of a row. */
private class RowLook(
    val badge: String,
    /** Null hands the badge to [MethodBadge], which colours HTTP methods by name. */
    val badgeRole: RoleColors?,
    val title: AnnotatedString,
    val secondary: String,
    val titleMuted: Boolean = false,
    /**
     * An extra chip for the tag row: what the entry is, once the badge slot has been spent naming
     * the transport — a graphql-ws message type (3c) or an SSE comment / retry (3j).
     */
    val trailingChip: String? = null,
    val trailingChipRole: RoleColors = RolePalette.Neutral,
)

private fun rowLook(summary: FeedRow, scoped: Boolean): RowLook = when {
    summary.isCloseFrame -> RowLook(
        badge = "WS",
        badgeRole = RolePalette.Teal,
        title = AnnotatedString("Connection closed"),
        secondary = summary.host.orEmpty() + summary.path.orEmpty(),
        titleMuted = true,
    )

    // 3L — one entry of a stream.
    summary.isStreamEvent -> {
        val kind = summary.subtype
        val title = when (kind) {
            // The comment text is the whole entry; it reads as the title, not as a payload.
            "comment" -> summary.preview?.takeIf { it.isNotBlank() } ?: "comment"
            "retry" -> "reconnect delay"
            else -> summary.eventName ?: "message"
        }
        if (scoped) {
            RowLook(
                badge = if (kind == "comment") ": comment" else kind.orEmpty(),
                badgeRole = if (kind == "event") RolePalette.Amber else RolePalette.Neutral,
                title = AnnotatedString(title),
                secondary = if (kind == "comment") "" else summary.preview.orEmpty(),
            )
        } else {
            // Among HTTP rows the transport comes first, exactly as it does for a frame (3c); the
            // entry kind is only worth a chip when it is not the ordinary one.
            RowLook(
                badge = "SSE",
                badgeRole = RolePalette.Amber,
                title = AnnotatedString(title),
                secondary = if (kind == "comment") summary.path.orEmpty() else summary.preview.orEmpty(),
                trailingChip = kind?.takeIf { it != "event" },
            )
        }
    }

    // 3c / 3k — a text frame that parsed as a graphql-ws message. The stored preview is the frame
    // as it arrived; the envelope is unwrapped here rather than at capture, so the frame screen
    // still shows what was actually on the wire.
    summary.isFrame && summary.gqlType != null -> {
        val payload = GraphQlParser.parseWsMessage(summary.preview)?.preview ?: summary.preview.orEmpty()
        if (scoped) {
            RowLook(
                badge = summary.gqlType,
                badgeRole = wsMessageColors(summary.gqlType),
                title = AnnotatedString(
                    summary.gqlOperationName ?: (summary.host.orEmpty() + summary.path.orEmpty())
                ),
                secondary = payload,
            )
        } else {
            // 3c: among HTTP rows the transport is the first thing to establish, so the chip stays
            // "WS" and the message type moves down to the tag row.
            RowLook(
                badge = "WS",
                badgeRole = RolePalette.Teal,
                title = AnnotatedString(summary.gqlOperationName ?: payload),
                secondary = summary.host.orEmpty() + summary.path.orEmpty(),
                trailingChip = summary.gqlType,
                trailingChipRole = wsMessageColors(summary.gqlType),
            )
        }
    }

    summary.isFrame -> RowLook(
        badge = "WS",
        badgeRole = RolePalette.Teal,
        title = AnnotatedString(
            summary.preview?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
                ?: "${summary.subtype ?: "frame"} frame"
        ),
        secondary = summary.host.orEmpty() + summary.path.orEmpty(),
    )

    // 3j — a text/event-stream response. Once ended it de-emphasises like a close row does.
    summary.isStream -> RowLook(
        badge = "SSE",
        badgeRole = RolePalette.Amber,
        title = AnnotatedString(summary.path ?: summary.url.orEmpty()),
        secondary = summary.host.orEmpty(),
        titleMuted = !summary.isStreamOpen,
    )

    // 3c — a GraphQL operation. The method moves down to the secondary line, where the endpoint
    // (always the same `/graphql`) needs it more than the title does.
    summary.kind == TransactionKind.GRAPHQL -> RowLook(
        badge = "GQL",
        badgeRole = RolePalette.Purple,
        title = operationTitle(summary) ?: AnnotatedString(summary.path.orEmpty()),
        secondary = listOfNotNull(summary.method, summary.host.orEmpty() + summary.path.orEmpty())
            .joinToString(" ")
            .trim(),
    )

    else -> RowLook(
        badge = summary.method.orEmpty(),
        badgeRole = null,
        title = AnnotatedString(summary.path ?: summary.url.orEmpty()),
        secondary = summary.host.orEmpty(),
    )
}

/** `query `**`FeedItems`** — the operation type set plain, its name bold (3c). Null when unnamed. */
private fun operationTitle(summary: FeedRow): AnnotatedString? {
    val name = summary.opName ?: return null
    return buildAnnotatedString {
        summary.opType?.let { append("$it ") }
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name) }
    }
}

/**
 * The right-hand mark of a row: a status code, a stream's liveness, a frame's direction, or — for
 * a stream event — the last-event-id it set.
 */
@Composable
private fun TrailingMark(summary: FeedRow) {
    when {
        summary.isCloseFrame -> CloseBadge()

        summary.isStreamEvent -> summary.eventId?.let {
            Text("id $it", style = NetstatType.Meta.copy(fontSize = 11.sp), maxLines = 1)
        }

        summary.isFrame -> WsDirectionBadge(summary.status)

        summary.isStream && summary.status != "failed" ->
            if (summary.isStreamOpen) {
                DotPill("LIVE", RolePalette.Green)
            } else {
                Pill("ENDED", RolePalette.Neutral, fontSize = 12.sp, horizontal = 8.dp)
            }

        // A GraphQL 200 whose body carried errors is not a success; the code goes amber to say so
        // before the strip below spells it out (3c/3f).
        (summary.gqlErrorCount ?: 0) > 0 && summary.statusCode != null ->
            Pill(summary.statusCode.toString(), RolePalette.Warn, fontSize = 12.sp, horizontal = 8.dp)

        else -> StatusBadge(statusCode = summary.statusCode, status = summary.status)
    }
}

/** graphql-ws message-type chips (3k): payload-bearing purple, errors amber, handshake neutral. */
private fun wsMessageColors(type: String): RoleColors = when (type) {
    "error", "connection_error" -> RolePalette.Warn
    "next", "data", "subscribe", "start", "complete", "stop" -> RolePalette.Purple
    else -> RolePalette.Neutral
}

/**
 * `24.3 KB · 142 ms · 09:41:07` — mono 11.5 muted with hairline separators. Close frames swap
 * size/duration for `1006 · abnormal closure`, streams count their events instead (3j), and stream
 * events show the sub-second because they arrive in bursts (3L).
 */
@Composable
private fun MetaLine(summary: FeedRow) {
    val formatter = if (summary.isStreamEvent) CLOCK_MS_FORMAT else CLOCK_FORMAT
    val time = formatter.format(Instant.ofEpochMilli(summary.timestamp))
    val parts: List<Pair<String, Color?>> = when {
        summary.isCloseFrame && summary.closeCode != null -> {
            val code = summary.closeCode
            val meaning = summary.closeReason?.takeIf { it.isNotBlank() } ?: wsCloseCodeMeaning(code)
            buildList {
                add(code.toString() to NetstatColors.Error)
                if (meaning.isNotBlank()) add(meaning to null)
                add(time to null)
            }
        }
        summary.isStream -> buildList {
            val events = summary.eventCount ?: 0
            add((if (events == 1) "1 event" else "$events events") to null)
            val bytes = summary.responseSize ?: 0L
            if (bytes > 0) add(formatSize(bytes) to null)
        }
        // A sub-entry's own bytes; a transaction's request plus response.
        summary.isSubEntry -> buildList {
            summary.size?.takeIf { it > 0 }?.let { add(formatSize(it) to null) }
            add(time to null)
        }
        else -> buildList {
            val totalSize = (summary.requestSize ?: 0L) + (summary.responseSize ?: 0L)
            if (totalSize > 0) add(formatSize(totalSize) to null)
            summary.durationMs?.takeIf { it > 0 }?.let { add(formatDuration(it) to null) }
            add(time to null)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, (part, color) ->
            if (index > 0) MetaSeparator()
            Text(
                part,
                style = NetstatType.Meta.copy(fontSize = 11.5.sp, color = color ?: NetstatColors.TextMuted),
                maxLines = 1,
            )
        }
        // A live stream's last cell keeps counting, so it is its own recomposition scope.
        if (summary.isStream) {
            MetaSeparator()
            StreamAge(summary)
        }
    }
}

@Composable
private fun MetaSeparator() {
    Text(" · ", style = NetstatType.Meta.copy(fontSize = 11.5.sp, color = NetstatColors.Outline))
}

/**
 * `34s open` while the stream is receiving, `6m 02s` once it ended. The ticking cell is scoped to
 * itself so a live row does not re-lay-out the whole card every second.
 */
@Composable
private fun StreamAge(summary: FeedRow) {
    val closedAt = summary.closedAt
    if (closedAt != null) {
        Text(
            formatDuration((closedAt - summary.timestamp).coerceAtLeast(0L)),
            style = NetstatType.Meta.copy(fontSize = 11.5.sp),
            maxLines = 1,
        )
        return
    }
    var now by remember(summary.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(summary.id) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    Text(
        "${formatElapsed((now - summary.timestamp).coerceAtLeast(0L))} open",
        style = NetstatType.Meta.copy(fontSize = 11.5.sp),
        maxLines = 1,
    )
}

/** Red CLOSE badge with an ✕ glyph — the WebSocket close frame of 1b. */
@Composable
private fun CloseBadge() {
    Row(
        modifier = Modifier
            .clip(NetstatShapes.Chip)
            .background(NetstatColors.ErrorRowBg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Close,
            contentDescription = null,
            tint = NetstatColors.Error,
            modifier = Modifier.size(11.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text("CLOSE", style = NetstatType.Badge.copy(color = NetstatColors.Error))
    }
}

/**
 * Accent chip naming the connection a sub-entry belongs to, with a chevron when tapping it scopes
 * the list there (3i/3L). The glyph separates the two: a link for a socket, a feed for a stream.
 */
@Composable
private fun ConnectionChip(label: String, isStream: Boolean, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .clip(NetstatShapes.Chip)
            .background(NetstatColors.AccentContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 8.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (isStream) Icons.Default.RssFeed else Icons.Default.Link,
            contentDescription = null,
            tint = NetstatColors.OnAccentContainer,
            modifier = Modifier.size(11.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = NetstatType.Chip.copy(fontSize = 11.sp, color = NetstatColors.OnAccentContainer),
            maxLines = 1,
        )
        if (onClick != null) {
            Icon(
                Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = NetstatColors.OnAccentContainer,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/** Display name of the socket or stream a row belongs to — the last path segment, else the host. */
internal fun connectionName(summary: FeedRow): String =
    connectionName(summary.path, summary.host)

/**
 * "14 frames · 2m 41s" — what the closing frame says about the connection it ended (1b). Null on
 * every other row: the projection only measures the connection where the chip is shown.
 */
private fun FeedRow.connectionSummary(): String? {
    val count = connectionFrames?.takeIf { it > 0 } ?: return null
    val frames = if (count == 1) "1 frame" else "$count frames"
    val lifetime = connectionLifetimeMs ?: 0L
    return if (lifetime > 0) "$frames · ${formatDuration(lifetime)}" else frames
}

/** Same rule off a transaction's request, for callers that hold a detail rather than a summary. */
internal fun connectionName(path: String?, host: String?): String =
    path?.trim('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: host
        ?: "socket"

private fun highlightText(text: AnnotatedString, query: String?): AnnotatedString {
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
                SpanStyle(background = NetstatColors.SearchHighlight),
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
    )
    val failed = get200.copy(
        id = 3, method = "GET", path = "/api/v2/profile", statusCode = null, status = "failed",
        durationMs = null, errorType = "SocketTimeoutException", errorMessage = "timeout",
    )
    val frame = FeedRow(
        id = 4, parentId = 40L, type = EntryType.WS_FRAME, timestamp = 1712400000000L,
        status = "received", subtype = "text", preview = "{\"event\":\"order.update\"}",
        size = 112L, host = "api.example.com", path = "/ws/orders", method = "GET",
    )
    val closeFrame = frame.copy(
        id = 5, subtype = "close", preview = null, closeCode = 1006,
        connectionFrames = 14, connectionLifetimeMs = 161_000L,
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
        kind = TransactionKind.GRAPHQL_WS, gqlType = "next", gqlOperationName = "OrderUpdates",
    )
    val liveStream = get200.copy(
        id = 9, path = "/v1/chat/stream", kind = TransactionKind.SSE, eventCount = 128,
        responseSize = 4_300L, contentType = "text/event-stream", durationMs = null,
        timestamp = System.currentTimeMillis() - 34_000L,
    )
    val endedStream = liveStream.copy(
        id = 10, path = "/orders/feed", eventCount = 214, responseSize = 19_000L,
        timestamp = 1712400000000L, closedAt = 1712400362000L,
    )
    val streamEvent = FeedRow(
        id = 11, parentId = 9L, type = EntryType.SSE_EVENT, timestamp = 1712400000812L,
        status = "received", subtype = "event", preview = "{\"delta\":\" looking at.\"}",
        size = 24L, host = "api.example.com", path = "/v1/chat/stream",
        kind = TransactionKind.SSE, eventName = "token", eventId = "128",
    )
    val streamComment = streamEvent.copy(
        id = 12, subtype = "comment", preview = "keep-alive", eventName = null, eventId = null,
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
            TransactionListItem(ListPreviewData.frame, onClick = {}, onScopeClick = { _, _, _ -> })
            TransactionListItem(
                ListPreviewData.closeFrame,
                onClick = {},
                onScopeClick = { _, _, _ -> },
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
            TransactionListItem(ListPreviewData.gqlSubscription, onClick = {}, onScopeClick = { _, _, _ -> })
            TransactionListItem(ListPreviewData.gqlSubscription, onClick = {}, scoped = true)
        }
    }
}

/** 3j / 3L — streams in the feed and the entries of a scoped one. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemStreamPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransactionListItem(ListPreviewData.liveStream, onClick = {})
            TransactionListItem(ListPreviewData.endedStream, onClick = {})
            TransactionListItem(ListPreviewData.streamEvent, onClick = {})
            TransactionListItem(ListPreviewData.streamComment, onClick = {})
        }
    }
}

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
