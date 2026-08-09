package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.HeadersCard
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.formatConnDuration
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.common.wsClock
import aam.netstat.internal.ui.list.connectionName
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/** Colored chip for the handshake status code — 101 reads as success, 4xx/5xx as an error. */
private fun handshakeRole(code: Int): RoleColors = when {
    code == 101 -> RolePalette.Green
    code >= 400 -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    else -> RolePalette.Neutral
}

@Composable
internal fun WebSocketConnectionScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onFrameClick: (Long) -> Unit,
    onViewFrames: (Long, String) -> Unit = { _, _ -> },
    onViewAnalytics: (Long) -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val stats by viewModel.webSocketStats.collectAsState(initial = emptyList())
    val frames by viewModel.webSocketFrames.collectAsState(initial = emptyList())
    val current = detail
    val url = current?.request?.url ?: current?.request?.host
    val closeFrame = frames.lastOrNull { it.closeCode != null }
    val state = wsConnState(current?.transaction?.status, closeFrame != null)
    // The stored handshake code — a socket that never reached 101 must not show a green chip.
    // The row is written at connect time, so a socket that failed during the handshake has no
    // response row at all: that is 2t's "never reached 101".
    val handshakeCode = current?.response?.statusCode?.takeIf { it > 0 }
    // A failed socket that *did* reach 101 died after the upgrade. It keeps the 1m layout — stats,
    // handshake response, frames — plus a failure banner; 2t's narrative would misdescribe it.
    val handshakeCompleted = handshakeCode == 101
    val neverUpgraded = state == WsConnState.Failed && !handshakeCompleted
    // A stored code is always worth showing once the handshake is over — including the 4xx a
    // server answered the upgrade with, which is now persisted instead of lost with the socket.
    val codeChip: (@Composable () -> Unit)? = handshakeCode
        ?.takeIf { state != WsConnState.Connecting }
        ?.let { code ->
            {
                Pill(
                    code.toString(),
                    handshakeRole(code),
                    fontSize = 10.sp,
                    radius = 8.dp,
                    vertical = 2.dp,
                )
            }
        }

    NetstatDetailScaffold(
        title = "WebSocket",
        subtitle = url,
        onBack = onBack,
        showDivider = state == WsConnState.Connecting || neverUpgraded,
        titleBadge = codeChip,
        loading = current == null,
        actions = {
            WsOverflowMenu(
                onAnalytics = { onViewAnalytics(transactionId) },
                onAllFrames = { onViewFrames(transactionId, connectionName(current?.request?.path, current?.request?.host)) },
            )
        },
    ) { innerPadding ->
        if (current != null) {
            val openedAt = current.transaction.timestamp
            val requestHeaders = HeaderParser.parse(current.request?.headers)
            // The persisted end of the connection; the frame timestamps are only a fallback for
            // rows captured before `closedAt` existed, or by an adapter that never sets it.
            val closedAt = current.transaction.closedAt
                ?: closeFrame?.timestamp
                ?: frames.lastOrNull()?.timestamp
            when {
                state == WsConnState.Connecting -> ConnectingContent(
                    openedAt = openedAt,
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )

                neverUpgraded -> FailedContent(
                    openedAt = openedAt,
                    closedAt = closedAt,
                    handshakeCode = handshakeCode,
                    closeCode = closeFrame?.closeCode,
                    errorType = current.transaction.errorType,
                    errorMessage = current.transaction.errorMessage,
                    requestHeaders = requestHeaders,
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )

                else -> ConnectedContent(
                    state = state,
                    openedAt = openedAt,
                    closedAt = closedAt,
                    frames = frames,
                    stats = stats,
                    requestHeaders = requestHeaders,
                    responseHeaders = HeaderParser.parse(current.response?.headers),
                    handshakeCode = handshakeCode,
                    closeFrame = closeFrame,
                    failure = if (state == WsConnState.Failed) {
                        WsFailure(current.transaction.errorType, current.transaction.errorMessage)
                    } else {
                        null
                    },
                    onViewFrames = { onViewFrames(transactionId, connectionName(current?.request?.path, current?.request?.host)) },
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )
            }
        }
    }
}

@Composable
private fun WsOverflowMenu(onAnalytics: () -> Unit, onAllFrames: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = NetstatColors.TextSecondary)
        }
        NetstatMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NetstatMenuItem(
                "Analytics",
                onClick = { expanded = false; onAnalytics() },
                icon = Icons.AutoMirrored.Filled.ShowChart,
            )
            NetstatMenuItem(
                "All frames",
                onClick = { expanded = false; onAllFrames() },
                icon = Icons.Default.FilterList,
            )
        }
    }
}

// ── 1m: connected / closed / failed-after-handshake ──────────────────────────────

/** Why a socket that already reached 101 stopped — the banner content of the 1m failed variant. */
private data class WsFailure(val errorType: String?, val errorMessage: String?)

/** Banner detail block: "1006 · abnormal closure" over "SocketTimeoutException: timeout…". */
private fun wsFailureDetailLines(
    closeCode: Int?,
    errorType: String?,
    errorMessage: String?,
): List<String> = buildList {
    closeCode?.let { code ->
        add("$code" + wsCloseCodeMeaning(code).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
    }
    val message = listOfNotNull(errorType, errorMessage?.takeIf { it.isNotBlank() }).joinToString(": ")
    if (message.isNotBlank()) add(message)
}

@Composable
private fun ConnectedContent(
    state: WsConnState,
    openedAt: Long,
    frames: List<WebSocketFrameRecord>,
    stats: List<WebSocketDirectionStats>,
    requestHeaders: List<Pair<String, List<String>>>,
    responseHeaders: List<Pair<String, List<String>>>,
    handshakeCode: Int?,
    closeFrame: WebSocketFrameRecord?,
    onViewFrames: () -> Unit,
    modifier: Modifier = Modifier,
    closedAt: Long? = null,
    failure: WsFailure? = null,
) {
    val terminated = !state.isLive
    val endAt = if (terminated) closedAt else null
    val subprotocol = responseHeaders.headerValue("sec-websocket-protocol")
    val extensions = responseHeaders.headerValue("sec-websocket-extensions")

    Column(modifier) {
        StatusCard(
            state = state,
            openedAt = openedAt,
            endAt = endAt,
            stats = stats,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 16.dp + systemBottomInset()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (failure != null) {
                StateBanner(
                    tone = BannerTone.Error,
                    icon = Icons.Default.Warning,
                    title = "Connection failed",
                    subtitle = "Dropped after the handshake completed",
                    detailLines = wsFailureDetailLines(
                        closeFrame?.closeCode,
                        failure.errorType,
                        failure.errorMessage,
                    ),
                )
            }
            ViewAllFramesCard(frames.size, onViewFrames)
            HeadersCard(
                headers = requestHeaders,
                title = "Upgrade request",
                count = null,
                leadingIcon = Icons.Default.ArrowUpward,
                leadingIconTint = RolePalette.Green.content,
                trailing = { NeutralMethodChip("GET") },
            )
            HeadersCard(
                headers = responseHeaders,
                title = "Handshake response",
                count = null,
                leadingIcon = Icons.Default.ArrowDownward,
                leadingIconTint = RolePalette.Green.content,
                trailing = { handshakeCode?.let { StatusChip(it) } },
            )
            if (subprotocol != null || extensions != null) {
                SubprotocolGrid(subprotocol, extensions)
            }
            LifecycleSummaryCard(
                closeCode = closeFrame?.closeCode,
                closeReason = closeFrame?.closeReason,
                failure = failure,
            )
        }
    }
}

private fun List<Pair<String, List<String>>>.headerValue(name: String): String? =
    firstOrNull { it.first.equals(name, ignoreCase = true) }
        ?.second?.joinToString(", ")?.takeIf { it.isNotBlank() }

@Composable
private fun StatusCard(
    state: WsConnState,
    openedAt: Long,
    endAt: Long?,
    stats: List<WebSocketDirectionStats>,
    modifier: Modifier = Modifier,
) {
    val sent = stats.firstOrNull { it.direction == "sent" }?.count ?: 0
    val received = stats.firstOrNull { it.direction == "received" }?.count ?: 0
    val traffic = stats.sumOf { it.totalSize }
    val trafficParts = formatSize(traffic).split(" ")
    val trafficValue = trafficParts.getOrElse(0) { formatSize(traffic) }
    val trafficUnit = trafficParts.getOrNull(1)

    val label: String
    val dotColor: Color
    val labelColor: Color
    when (state) {
        WsConnState.Failed -> {
            label = "Failed"
            dotColor = NetstatColors.Error
            labelColor = NetstatColors.Error
        }

        WsConnState.Closed -> {
            label = "Closed"
            dotColor = NetstatColors.TextMuted
            labelColor = NetstatColors.TextSecondary
        }

        WsConnState.Interrupted -> {
            label = "Interrupted"
            dotColor = NetstatColors.TextMuted
            labelColor = NetstatColors.TextSecondary
        }

        else -> {
            label = "Connected"
            dotColor = NetstatColors.SecureGreen
            labelColor = NetstatColors.SecureGreen
        }
    }
    // Only a live socket keeps ticking; a terminated one with no captured end time simply
    // drops the duration rather than counting up as if it were still open.
    val live = state.isLive
    val elapsed = if (live || endAt != null) wsElapsedMs(openedAt, endAt) else null
    val subtitle = "opened ${wsClock(openedAt)}" +
        (elapsed?.let { " · ${formatConnDuration(it)}" } ?: "")

    NetstatCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
            )
            Spacer(Modifier.weight(1f))
            Text(subtitle, style = NetstatType.Meta)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(NetstatColors.DividerStrong),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            StatColumn("Sent", sent.toString(), null, RolePalette.Blue.content, Modifier.weight(1f))
            StatColumn("Received", received.toString(), null, RolePalette.Green.content, Modifier.weight(1f))
            StatColumn("Traffic", trafficValue, trafficUnit, NetstatColors.TextPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatColumn(
    label: String,
    value: String,
    unit: String?,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.background(NetstatColors.Screen).padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                style = NetstatType.StatValueSmall.copy(color = valueColor),
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
            if (unit != null) {
                Text(
                    unit,
                    style = NetstatType.Meta.copy(fontSize = 11.sp),
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label.uppercase(),
            style = NetstatType.SectionLabel.copy(
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
                color = NetstatColors.TextMuted,
            ),
        )
    }
}

@Composable
private fun ViewAllFramesCard(frameCount: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.AccentContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(NetstatColors.Screen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.FilterList,
                contentDescription = null,
                tint = NetstatColors.OnAccentContainer,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("View all $frameCount frames", style = NetstatType.CardTitle.copy(color = NetstatColors.OnAccentContainer))
            Spacer(Modifier.height(2.dp))
            Text(
                "Filters the list to this socket",
                style = NetstatType.Body.copy(fontSize = 11.5.sp, color = NetstatColors.OnAccentContainerMuted),
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NetstatColors.OnAccentContainer,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun NeutralMethodChip(text: String) {
    Pill(text, RolePalette.Neutral, fontSize = 11.sp, radius = 8.dp, vertical = 1.dp, fontWeight = FontWeight.Medium)
}

@Composable
private fun StatusChip(code: Int) {
    Pill(code.toString(), handshakeRole(code), fontSize = 11.sp, radius = 8.dp, vertical = 1.dp)
}

@Composable
private fun SubprotocolGrid(subprotocol: String?, extensions: String?) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (subprotocol != null) {
            StatCell("Subprotocol", subprotocol, Modifier.weight(1f), valueFontSize = 13.sp)
        }
        if (extensions != null) {
            StatCell("Extensions", extensions, Modifier.weight(1f), valueFontSize = 12.sp)
        }
    }
}

/**
 * 1m's trailing card: "Still open" until a close frame arrives, then the code & reason — or
 * "Failed" with the error when the socket died after the handshake without a close frame.
 */
@Composable
private fun LifecycleSummaryCard(closeCode: Int?, closeReason: String?, failure: WsFailure?) {
    val failed = failure != null
    val title = when {
        closeCode != null -> "Closed"
        failed -> "Failed"
        else -> "Still open"
    }
    val subtitle = when {
        closeCode != null -> {
            val meaning = closeReason?.takeIf { it.isNotBlank() } ?: wsCloseCodeMeaning(closeCode)
            "$closeCode" + (meaning.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        }

        failed -> listOfNotNull(
            failure.errorType,
            failure.errorMessage?.takeIf { it.isNotBlank() },
        ).joinToString(": ").ifBlank { "Closed without a close frame" }

        else -> "Close code & reason appear here on disconnect"
    }

    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Schedule,
                contentDescription = null,
                tint = if (failed) NetstatColors.Error else NetstatColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = NetstatType.CardTitle.copy(fontSize = 12.5.sp))
                Spacer(Modifier.height(1.dp))
                Text(subtitle, style = NetstatType.Meta.copy(fontSize = 11.sp))
            }
        }
    }
}

// ── 2s: connecting, handshake in flight ──────────────────────────────────────────

@Composable
private fun ConnectingContent(openedAt: Long, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StateBanner(
            tone = BannerTone.Warning,
            title = "Connecting…",
            subtitle = "handshake sent ${wsClock(openedAt)}",
        )
        WsLifecycleCard {
            WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", wsClock(openedAt))
            WsLifecycleRow(LifecycleDot.Pending, "Waiting for 101 Switching Protocols", "—", muted = true)
        }
        NoFramesYetRow()
    }
}

@Composable
private fun NoFramesYetRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            color = NetstatColors.Accent,
            trackColor = NetstatColors.SpinnerTrack,
            strokeWidth = 2.5.dp,
        )
        Text("No frames yet", style = NetstatType.Body.copy(color = NetstatColors.TextMuted))
    }
}

// ── 2t: failed, never reached 101 ────────────────────────────────────────────────

/**
 * Sockets that never reached 101: the row exists from connect time, so this covers both a socket
 * that died mid-handshake (no response stored at all) and one the server answered with a non-101
 * code. A socket that reached 101 and then died renders the 1m layout with a failure banner
 * instead — see [ConnectedContent] — because this copy would misdescribe it.
 */
@Composable
private fun FailedContent(
    openedAt: Long,
    closedAt: Long?,
    closeCode: Int?,
    errorType: String?,
    errorMessage: String?,
    requestHeaders: List<Pair<String, List<String>>>,
    modifier: Modifier = Modifier,
    handshakeCode: Int? = null,
) {
    var showHeaders by rememberSaveable { mutableStateOf(false) }
    val detailLines = wsFailureDetailLines(closeCode, errorType, errorMessage)

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StateBanner(
            tone = BannerTone.Error,
            icon = Icons.Default.Warning,
            title = "Connection failed",
            subtitle = "Closed before the handshake completed",
            detailLines = detailLines,
        )
        WsLifecycleCard {
            WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", wsClock(openedAt))
            WsLifecycleRow(
                LifecycleDot.Failed,
                "101 Switching Protocols",
                handshakeCode?.let { "$it received" } ?: "never received",
            )
            WsLifecycleRow(LifecycleDot.Failed, "Closed", closedAt?.let { wsClock(it) } ?: "—")
        }
        if (requestHeaders.isNotEmpty()) {
            NetstatDrillRow(
                title = "Upgrade request",
                subtitle = "${requestHeaders.size} headers sent",
                onClick = { showHeaders = !showHeaders },
                subtitleMono = true,
            )
            if (showHeaders) {
                HeadersCard(
                    headers = requestHeaders,
                    title = "Upgrade request",
                    count = null,
                    leadingIcon = Icons.Default.ArrowUpward,
                    leadingIconTint = RolePalette.Green.content,
                    trailing = { NeutralMethodChip("GET") },
                )
            }
        }
    }
}

// --- Previews ---

private val previewWsStats = listOf(
    WebSocketDirectionStats(direction = "sent", count = 14, totalSize = 1_434L),
    WebSocketDirectionStats(direction = "received", count = 27, totalSize = 18_842L),
)

private const val PREVIEW_OPENED_AT = 1_712_400_000_000L

private val previewUpgradeHeaders = listOf(
    "connection" to listOf("Upgrade"),
    "upgrade" to listOf("websocket"),
    "sec-websocket-version" to listOf("13"),
    "sec-websocket-key" to listOf("dGhlIHNhbXBsZSBub25jZQ=="),
    "sec-websocket-protocol" to listOf("json.v2", "json.v1"),
    "origin" to listOf("https://app.example.com"),
    "authorization" to listOf("**"),
)

private val previewHandshakeHeaders = listOf(
    "upgrade" to listOf("websocket"),
    "connection" to listOf("Upgrade"),
    "sec-websocket-accept" to listOf("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="),
    "sec-websocket-protocol" to listOf("json.v2"),
)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 780)
@Composable
private fun WebSocketConnectedPreview() {
    NetstatTheme {
        ConnectedContent(
            state = WsConnState.Connected,
            openedAt = System.currentTimeMillis() - 192_000L,
            frames = emptyList(),
            stats = previewWsStats,
            requestHeaders = previewUpgradeHeaders,
            responseHeaders = previewHandshakeHeaders,
            handshakeCode = 101,
            closeFrame = null,
            onViewFrames = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 780)
@Composable
private fun WebSocketFailedAfterHandshakePreview() {
    NetstatTheme {
        ConnectedContent(
            state = WsConnState.Failed,
            openedAt = PREVIEW_OPENED_AT,
            frames = emptyList(),
            stats = previewWsStats,
            requestHeaders = previewUpgradeHeaders,
            responseHeaders = previewHandshakeHeaders,
            handshakeCode = 101,
            closeFrame = null,
            onViewFrames = {},
            closedAt = PREVIEW_OPENED_AT + 63_000L,
            failure = WsFailure("SocketTimeoutException", "timeout after 10000 ms"),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun WebSocketConnectingPreview() {
    NetstatTheme { ConnectingContent(openedAt = PREVIEW_OPENED_AT) }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 480)
@Composable
private fun WebSocketFailedPreview() {
    NetstatTheme {
        FailedContent(
            openedAt = PREVIEW_OPENED_AT,
            closedAt = PREVIEW_OPENED_AT + 10_000L,
            closeCode = 1006,
            errorType = "SocketTimeoutException",
            errorMessage = "timeout after 10000 ms",
            requestHeaders = previewUpgradeHeaders,
        )
    }
}

/** Rejected upgrade: no frame ever arrived, so both times come from the transaction row. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 480)
@Composable
private fun WebSocketUpgradeRejectedPreview() {
    NetstatTheme {
        FailedContent(
            openedAt = PREVIEW_OPENED_AT,
            closedAt = PREVIEW_OPENED_AT + 4_200L,
            closeCode = null,
            errorType = "ProtocolException",
            errorMessage = "Expected HTTP 101 response but was '401 Unauthorized'",
            requestHeaders = previewUpgradeHeaders,
            handshakeCode = 401,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun WebSocketStatusCardPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusCard(
                state = WsConnState.Connected,
                openedAt = System.currentTimeMillis() - 192_000L,
                endAt = null,
                stats = previewWsStats,
            )
            StatusCard(
                state = WsConnState.Closed,
                openedAt = PREVIEW_OPENED_AT,
                endAt = PREVIEW_OPENED_AT + 63_000L,
                stats = previewWsStats,
            )
            StatusCard(
                state = WsConnState.Failed,
                openedAt = PREVIEW_OPENED_AT,
                endAt = PREVIEW_OPENED_AT + 63_000L,
                stats = previewWsStats,
            )
            ViewAllFramesCard(frameCount = 41, onClick = {})
        }
    }
}
