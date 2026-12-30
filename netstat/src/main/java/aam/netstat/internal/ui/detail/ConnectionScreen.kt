package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.common.CardActionPadding
import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.IconTile
import aam.netstat.internal.ui.common.StatRow
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.HeadersCard
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatConfirmDialog
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.Verdict
import aam.netstat.internal.ui.common.VerdictBanner
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.netstatCardSurface
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.common.wsClock
import aam.netstat.internal.ui.list.connectionKey
import aam.netstat.internal.ui.list.connectionName
import aam.netstat.internal.ui.theme.NetstatColors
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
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
@Composable
@ReadOnlyComposable
private fun handshakeRole(code: Int, webSocket: Boolean = true): RoleColors = when {
    // Another protocol's code means what that protocol says (an MQTT CONNACK 0 is success); only
    // the HTTP-ness of a WebSocket handshake lets the colour judge it.
    !webSocket -> RolePalette.Neutral
    code == 101 -> RolePalette.Green
    code >= 400 -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    else -> RolePalette.Neutral
}

/**
 * One connection: a WebSocket (designs 1m / 2s / 2t), or any protocol a host reports through
 * `Netstat.openConnection`. The layout is the same; what only a socket has — the 101 upgrade, its
 * headers' subprotocol and extensions, close codes with RFC 6455 meanings — appears only for one,
 * and the words come from [ConnectionWords].
 */
@Composable
internal fun ConnectionScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onFrameClick: (Long) -> Unit,
    onViewFrames: (id: Long, name: String, protocol: String?) -> Unit = { _, _, _ -> },
    onViewAnalytics: (Long) -> Unit = {},
    onNavigateToTls: (Long) -> Unit = {},
    /**
     * Where to go once the socket is deleted. Not simply back: this screen is also opened from one
     * of its frames, and back would land on a frame that no longer exists.
     */
    onDeleted: () -> Unit = onBack,
    /** Hides this socket's frames from the timeline: (socket id, connection key), handled by the list. */
    onMuteMessages: (Long, String) -> Unit = { _, _ -> },
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState()
    val stats by viewModel.webSocketStats.collectAsState()
    val summary by viewModel.connectionSummary.collectAsState()
    val dialog by viewModel.dialog.collectAsState()
    val current = detail
    val words = ConnectionWords.of(current?.transaction?.protocol)
    val url = current?.request?.url ?: current?.request?.host
    val closeFrameCode = summary?.closeCode
    val state = wsConnState(current?.transaction?.status, closeFrameCode != null)
    // How it ended: a WebSocket's close frame, or the code and reason another protocol reported
    // with closed() — those live on the connection's own row.
    val closeCode = closeFrameCode ?: current?.transaction?.closeCode
    val closeReason = summary?.closeReason ?: current?.transaction?.closeReason
    // The stored handshake code — a socket that never reached 101 must not show a green chip.
    // The row is written at connect time, so a socket that failed during the handshake has no
    // response row at all: that is 2t's "never reached 101".
    val handshakeCode = current?.response?.statusCode?.takeIf { it > 0 }
    // A failed socket that *did* reach 101 died after the upgrade. It keeps the 1m layout — stats,
    // handshake response, frames — plus a failure banner; 2t's narrative would misdescribe it.
    // Another protocol has no upgrade: it got as far as open if it reported opened() (a response
    // row) or exchanged a message.
    val handshakeCompleted = if (words.isWebSocket) handshakeCode == 101 else current?.response != null || summary?.lastAt != null
    val neverUpgraded = state == WsConnState.Failed && !handshakeCompleted
    // A stored code is always worth showing once the handshake is over — including the 4xx a
    // server answered the upgrade with, which is now persisted instead of lost with the socket.
    val codeChip: (@Composable () -> Unit)? = handshakeCode
        ?.takeIf { state != WsConnState.Connecting }
        ?.let { code ->
            {
                StatusChip(code, words.isWebSocket)
            }
        }

    NetstatDetailScaffold(
        title = words.title,
        subtitle = url,
        onBack = onBack,
        titleBadge = codeChip,
        loading = current == null,
        actions = {
            WsOverflowMenu(
                thing = words.thing,
                onAnalytics = { onViewAnalytics(transactionId) },
                onExport = { viewModel.openDialog(DetailDialog.Export) },
                onMute = current?.request?.let { req ->
                    { onMuteMessages(transactionId, connectionKey(req.host, req.path)) }
                },
                onDelete = { viewModel.openDialog(DetailDialog.ConfirmDelete) },
                // Not while it is open: its frames keep arriving and would have nothing to hang off.
                deleteEnabled = current != null && !state.isLive,
            )
        },
    ) { innerPadding ->
        if (current != null) {
            val openedAt = current.transaction.timestamp
            val requestHeaders = HeaderParser.parse(current.request?.headers)
            // The persisted end of the connection; the frame timestamps are only a fallback for
            // rows captured before `closedAt` existed, or by an adapter that never sets it.
            val closedAt = current.transaction.closedAt
                ?: summary?.closeAt
                ?: summary?.lastAt
            when {
                state == WsConnState.Connecting -> ConnectingContent(
                    words = words,
                    openedAt = openedAt,
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )

                neverUpgraded -> FailedContent(
                    words = words,
                    openedAt = openedAt,
                    closedAt = closedAt,
                    handshakeCode = handshakeCode,
                    closeCode = closeCode,
                    closeReason = closeReason,
                    errorType = current.transaction.errorType,
                    errorMessage = current.transaction.errorMessage,
                    requestHeaders = requestHeaders,
                    tags = current.tags,
                    onAddTag = { viewModel.openDialog(DetailDialog.AddTag) },
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )

                else -> ConnectedContent(
                    words = words,
                    state = state,
                    openedAt = openedAt,
                    closedAt = closedAt,
                    stats = stats,
                    requestHeaders = requestHeaders,
                    responseHeaders = HeaderParser.parse(current.response?.headers),
                    handshakeCode = handshakeCode,
                    closeCode = closeCode,
                    closeReason = closeReason,
                    droppedMessages = current.transaction.droppedMessages ?: 0,
                    failure = if (state == WsConnState.Failed) {
                        WsFailure(current.transaction.errorType, current.transaction.errorMessage)
                    } else {
                        null
                    },
                    onViewFrames = {
                    onViewFrames(transactionId, connectionName(current.request?.path, current.request?.host), current.transaction.protocol)
                },
                    security = current.response?.takeIf { it.tlsVersion != null }?.let { response ->
                        { SecurityDrillRow(response, current.request?.host) { onNavigateToTls(transactionId) } }
                    },
                    tags = current.tags,
                    onAddTag = { viewModel.openDialog(DetailDialog.AddTag) },
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )
            }
        }
    }

    // The handshake and every frame — JSON, HAR (Chrome's _webSocketMessages) or a transcript.
    if (dialog == DetailDialog.Export) {
        ExportSheet(transactionIds = listOf(transactionId), onDismiss = { viewModel.closeDialog() })
    }

    if (dialog == DetailDialog.AddTag) {
        AddTagDialog(
            onAdd = { viewModel.addTag(it); viewModel.closeDialog() },
            onDismiss = { viewModel.closeDialog() },
        )
    }

    if (dialog == DetailDialog.ConfirmDelete) {
        NetstatConfirmDialog(
            title = "Delete this ${words.title}?",
            message = (if (words.isWebSocket) "The handshake and every captured frame" else "This connection and every captured message") +
                " will be deleted from this device. Everything else you captured is kept.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTransaction()
                onDeleted()
            },
            onDismiss = { viewModel.closeDialog() },
        )
    }
}

@Composable
private fun WsOverflowMenu(
    thing: String,
    onAnalytics: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    deleteEnabled: Boolean,
    /** Null until the socket's request row is known — its host and path are the mute's key. */
    onMute: (() -> Unit)? = null,
) {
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
                "Export…",
                onClick = { expanded = false; onExport() },
                icon = Icons.Default.Share,
            )
            // The long-press action of a frame row, here as well: this is where a chatty socket is
            // usually noticed. The list carries it out, since that is the screen it changes.
            if (onMute != null) {
                NetstatMenuItem(
                    "Hide this $thing's messages",
                    onClick = { expanded = false; onMute() },
                    icon = Icons.Default.VisibilityOff,
                )
            }
            // No "All frames" here: the screen's own card is that action, one tap away.
            NetstatMenuDivider()
            NetstatMenuItem(
                text = "Delete",
                icon = Icons.Default.Delete,
                destructive = true,
                enabled = deleteEnabled,
                onClick = { expanded = false; onDelete() },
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
    closeReason: String?,
    errorType: String?,
    errorMessage: String?,
    webSocket: Boolean = true,
): List<String> = buildList {
    closeCode?.let { code -> add(closeLabel(code, closeReason, webSocket)) }
    val message = listOfNotNull(errorType, errorMessage?.takeIf { it.isNotBlank() }).joinToString(": ")
    if (message.isNotBlank()) add(message)
}

/**
 * "1000 · normal closure" for a WebSocket, whose codes RFC 6455 defines; another protocol's code
 * is only what it reported, with its reason.
 */
private fun closeLabel(code: Int, reason: String?, webSocket: Boolean): String =
    if (webSocket) wsCloseLabel(code, reason) else listOfNotNull(code.toString(), reason?.takeIf { it.isNotBlank() }).joinToString(" · ")

@Composable
private fun ConnectedContent(
    words: ConnectionWords,
    state: WsConnState,
    openedAt: Long,
    stats: List<WebSocketDirectionStats>,
    requestHeaders: List<Pair<String, List<String>>>,
    responseHeaders: List<Pair<String, List<String>>>,
    handshakeCode: Int?,
    closeCode: Int?,
    closeReason: String?,
    onViewFrames: () -> Unit,
    modifier: Modifier = Modifier,
    closedAt: Long? = null,
    failure: WsFailure? = null,
    /** The Security drill row, when the handshake ran over TLS. */
    security: (@Composable () -> Unit)? = null,
    tags: List<String> = emptyList(),
    onAddTag: () -> Unit = {},
    droppedMessages: Int = 0,
) {
    val terminated = !state.isLive
    val endAt = if (terminated) closedAt else null
    val subprotocol = responseHeaders.headerValue("sec-websocket-protocol")
    val extensions = responseHeaders.headerValue("sec-websocket-extensions")

    val scroll = rememberScrollState()
    Column(modifier) {
        StatusCard(
            state = state,
            openedAt = openedAt,
            endAt = endAt,
            stats = stats,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .scrollEdge(scroll)
                .verticalScroll(scroll)
                .padding(horizontal = 14.dp)
                .padding(bottom = 16.dp + systemBottomInset()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (failure != null) {
                val detail = wsFailureDetailLines(
                    closeCode,
                    closeReason,
                    failure.errorType,
                    failure.errorMessage,
                    words.isWebSocket,
                ).joinToString("\n")
                VerdictBanner(
                    Verdict.Failed,
                    title = "Connection failed",
                    subtitle = if (words.isWebSocket) "Dropped after the handshake completed" else "Dropped after it opened",
                    icon = Icons.Default.Warning,
                    detail = detail,
                    copyText = detail,
                )
            }
            // The recorder's budget was exceeded: the list below is not everything that was sent.
            if (droppedMessages > 0) {
                StateBanner(
                    tone = BannerTone.Warning,
                    icon = Icons.Default.Warning,
                    title = "${words.count(droppedMessages)} not recorded",
                    subtitle = "They arrived faster than they could be stored, so the list has gaps",
                )
            }
            ViewAllFramesCard(words, stats.sumOf { it.count }, onViewFrames)
            // Closed by default: this screen is opened to watch frames, and the handshake is
            // reference material you go looking for. Open, the two of them are a screenful of
            // headers over a 46dp title that only repeats what the screen is already about —
            // closed, that title *is* the card, and the count says what opening it gets you.
            if (words.isWebSocket) {
                HandshakeHeadersCard(
                    headers = requestHeaders,
                    title = "Upgrade request",
                    trailing = { Pill("GET") },
                )
                HandshakeHeadersCard(
                    headers = responseHeaders,
                    title = "Handshake response",
                    trailing = { handshakeCode?.let { StatusChip(it) } },
                )
                if (subprotocol != null || extensions != null) {
                    SubprotocolGrid(subprotocol, extensions)
                }
            } else {
                // What the host reported, if anything: openConnection's headers, opened()'s reply.
                if (requestHeaders.isNotEmpty()) HandshakeHeadersCard(headers = requestHeaders, title = "Request headers")
                if (responseHeaders.isNotEmpty() || handshakeCode != null) {
                    HandshakeHeadersCard(
                        headers = responseHeaders,
                        title = "Response",
                        trailing = { handshakeCode?.let { StatusChip(it, webSocket = false) } },
                    )
                }
            }
            security?.invoke()
            LifecycleSummaryCard(
                state = state,
                closeCode = closeCode,
                closeReason = closeReason,
                failure = failure,
                webSocket = words.isWebSocket,
            )
            TagsCard(tags, onAddTag = onAddTag)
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
        (elapsed?.let { " · ${formatConnAge(it, live)}" } ?: "")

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
private fun ViewAllFramesCard(words: ConnectionWords, frameCount: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .netstatCardSurface(NetstatColors.AccentContainer)
            .clickable(onClick = onClick)
            .padding(CardActionPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(Icons.Default.FilterList, tint = NetstatColors.OnAccentContainer, background = NetstatColors.Screen)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("View all ${words.count(frameCount)}", style = NetstatType.CardTitle.copy(color = NetstatColors.OnAccentContainer))
            Spacer(Modifier.height(2.dp))
            Text(
                "Filters the list to this ${words.thing}",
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
private fun StatusChip(code: Int, webSocket: Boolean = true) {
    Pill(code.toString(), handshakeRole(code, webSocket))
}

@Composable
private fun SubprotocolGrid(subprotocol: String?, extensions: String?) {
    StatRow { cell ->
        if (subprotocol != null) {
            StatCell("Subprotocol", subprotocol, cell, valueFontSize = 13.sp)
        }
        if (extensions != null) {
            StatCell("Extensions", extensions, cell, valueFontSize = 12.sp)
        }
    }
}

/**
 * 1m's trailing card: "Still open" while it is, then the code & reason — or "Failed" with the error
 * when it died after opening. A connection that ended with no close code (a WebSocket cancelled,
 * one closed with no frame, another protocol's plain closed()) says how it ended, not "Still open"
 * — which it used to, because only a close frame counted as an end.
 */
@Composable
private fun LifecycleSummaryCard(
    state: WsConnState,
    closeCode: Int?,
    closeReason: String?,
    failure: WsFailure?,
    webSocket: Boolean = true,
) {
    val failed = failure != null
    val title = when {
        closeCode != null -> "Closed"
        failed -> "Failed"
        state == WsConnState.Interrupted -> "Interrupted"
        !state.isLive -> "Closed"
        else -> "Still open"
    }
    val subtitle = when {
        closeCode != null -> closeLabel(closeCode, closeReason, webSocket)

        failed -> listOfNotNull(
            failure.errorType,
            failure.errorMessage?.takeIf { it.isNotBlank() },
        ).joinToString(": ").ifBlank { if (webSocket) "Closed without a close frame" else "Closed with no reason given" }

        state == WsConnState.Interrupted -> "The app stopped while it was open; the capture ends here"
        !state.isLive -> closeReason?.takeIf { it.isNotBlank() }
            ?: if (webSocket) "Closed without a close frame" else "Closed with no reason given"

        else -> if (webSocket) "Close code & reason appear here on disconnect" else "How it ended appears here when it closes"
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
private fun ConnectingContent(words: ConnectionWords, openedAt: Long, modifier: Modifier = Modifier) {
    NetstatCardColumn(modifier = modifier) {
        StateBanner(
            tone = BannerTone.Warning,
            title = "Connecting…",
            subtitle = (if (words.isWebSocket) "handshake sent " else "started ") + wsClock(openedAt),
        )
        WsLifecycleCard {
            if (words.isWebSocket) {
                row { WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", wsClock(openedAt)) }
                row { WsLifecycleRow(LifecycleDot.Pending, "Waiting for 101 Switching Protocols", "—", muted = true) }
            } else {
                row { WsLifecycleRow(LifecycleDot.Done, "Connection started", wsClock(openedAt)) }
                row { WsLifecycleRow(LifecycleDot.Pending, "Waiting for it to open", "—", muted = true) }
            }
        }
        NoFramesYetRow(words)
    }
}

@Composable
private fun NoFramesYetRow(words: ConnectionWords) {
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
        Text("No ${words.messages} yet", style = NetstatType.Body.copy(color = NetstatColors.TextMuted))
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
    words: ConnectionWords,
    openedAt: Long,
    closedAt: Long?,
    closeCode: Int?,
    errorType: String?,
    errorMessage: String?,
    requestHeaders: List<Pair<String, List<String>>>,
    modifier: Modifier = Modifier,
    handshakeCode: Int? = null,
    closeReason: String? = null,
    tags: List<String> = emptyList(),
    onAddTag: () -> Unit = {},
) {
    val detail = wsFailureDetailLines(closeCode, closeReason, errorType, errorMessage, words.isWebSocket).joinToString("\n")

    val scroll = rememberScrollState()
    Column(
        modifier = modifier.scrollEdge(scroll).verticalScroll(scroll).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VerdictBanner(
            Verdict.Failed,
            title = "Connection failed",
            subtitle = if (words.isWebSocket) "Closed before the handshake completed" else "Failed before it opened",
            icon = Icons.Default.Warning,
            detail = detail,
            copyText = detail,
        )
        WsLifecycleCard {
            if (words.isWebSocket) {
                row { WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", wsClock(openedAt)) }
                row {
                    WsLifecycleRow(
                        LifecycleDot.Failed,
                        "101 Switching Protocols",
                        handshakeCode?.let { "$it received" } ?: "never received",
                    )
                }
            } else {
                row { WsLifecycleRow(LifecycleDot.Done, "Connection started", wsClock(openedAt)) }
                row { WsLifecycleRow(LifecycleDot.Failed, "Opened", "never") }
            }
            row { WsLifecycleRow(LifecycleDot.Failed, "Closed", closedAt?.let { wsClock(it) } ?: "—") }
        }
        if (requestHeaders.isNotEmpty()) {
            HandshakeHeadersCard(
                headers = requestHeaders,
                title = if (words.isWebSocket) "Upgrade request" else "Request headers",
                trailing = if (words.isWebSocket) ({ Pill("GET") }) else null,
            )
        }
        TagsCard(tags, onAddTag = onAddTag)
    }
}

/**
 * A handshake's headers on the connection screen (1m): the card, closed.
 *
 * One treatment for both states of the screen. The failed variant used to put a [NetstatDrillRow]
 * titled "Upgrade request" above a card titled "Upgrade request" — the same words twice, because
 * the row was carrying the disclosure the card had no way to.
 *
 * The open/closed answer is a leaf toggle on one card and nothing on the screen reads it, so it is
 * the `rememberSaveable` exception rather than ViewModel state; a rotation keeps it.
 */
@Composable
private fun HandshakeHeadersCard(
    headers: List<Pair<String, List<String>>>,
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    HeadersCard(
        headers = headers,
        expanded = expanded,
        onToggle = { expanded = !expanded },
        modifier = modifier,
        title = title,
        trailing = trailing,
    )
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
            words = ConnectionWords.of(null),
            state = WsConnState.Connected,
            openedAt = System.currentTimeMillis() - 192_000L,
            stats = previewWsStats,
            requestHeaders = previewUpgradeHeaders,
            responseHeaders = previewHandshakeHeaders,
            handshakeCode = 101,
            closeCode = null,
            closeReason = null,
            onViewFrames = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 780)
@Composable
private fun WebSocketFailedAfterHandshakePreview() {
    NetstatTheme {
        ConnectedContent(
            words = ConnectionWords.of(null),
            state = WsConnState.Failed,
            openedAt = PREVIEW_OPENED_AT,
            stats = previewWsStats,
            requestHeaders = previewUpgradeHeaders,
            responseHeaders = previewHandshakeHeaders,
            handshakeCode = 101,
            closeCode = null,
            closeReason = null,
            onViewFrames = {},
            closedAt = PREVIEW_OPENED_AT + 63_000L,
            failure = WsFailure("SocketTimeoutException", "timeout after 10000 ms"),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun WebSocketConnectingPreview() {
    NetstatTheme { ConnectingContent(words = ConnectionWords.of(null), openedAt = PREVIEW_OPENED_AT) }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 480)
@Composable
private fun WebSocketFailedPreview() {
    NetstatTheme {
        FailedContent(
            words = ConnectionWords.of(null),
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
            words = ConnectionWords.of(null),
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
            ViewAllFramesCard(words = ConnectionWords.of(null), frameCount = 41, onClick = {})
        }
    }
}
