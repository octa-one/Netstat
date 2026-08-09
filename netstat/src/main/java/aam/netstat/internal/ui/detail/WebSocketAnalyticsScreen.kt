package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.formatConnDuration
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.common.wsClock
import aam.netstat.internal.ui.list.connectionName
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * 2r — WebSocket analytics: connection banner, sent/received frame + byte counts, the frame-rate
 * histogram over the last few minutes, and a drill into all frames.
 *
 * The design's ping/pong round-trip card is deliberately absent: neither OkHttp's WebSocketListener
 * nor Ktor's default session surfaces ping/pong control frames, so it could only ever have shown an
 * explanation of its own emptiness.
 */
@Composable
internal fun WebSocketAnalyticsScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onViewFrames: (Long, String) -> Unit = { _, _ -> },
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val stats by viewModel.webSocketStats.collectAsState(initial = emptyList())
    val frames by viewModel.webSocketFrames.collectAsState(initial = emptyList())
    val current = detail
    val url = current?.request?.url ?: current?.request?.host

    NetstatDetailScaffold(
        title = "WebSocket",
        subtitle = url,
        onBack = onBack,
        loading = current == null,
        actions = { AnalyticsOverflowMenu(onAllFrames = { onViewFrames(transactionId, connectionName(current?.request?.path, current?.request?.host)) }) },
    ) { innerPadding ->
        if (current != null) {
            val closeFrame = frames.lastOrNull { it.closeCode != null }
            val state = wsConnState(current.transaction.status, closeFrame != null)
            val live = state.isLive
            val lastFrameAt = frames.lastOrNull()?.timestamp
            // Persisted end of the connection; frame timestamps only back it up for rows an
            // adapter closed without recording one.
            val closedAt = current.transaction.closedAt ?: closeFrame?.timestamp ?: lastFrameAt
            WebSocketAnalyticsContent(
                state = state,
                openedAt = current.transaction.timestamp,
                endAt = if (live) null else closedAt,
                frameTimestamps = frames.map { it.timestamp },
                stats = stats,
                frameCount = frames.size,
                onViewFrames = { onViewFrames(transactionId, connectionName(current?.request?.path, current?.request?.host)) },
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        }
    }
}

@Composable
private fun AnalyticsOverflowMenu(onAllFrames: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = NetstatColors.TextSecondary)
        }
        NetstatMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NetstatMenuItem(
                "All frames",
                onClick = { expanded = false; onAllFrames() },
                icon = Icons.Default.FilterList,
            )
        }
    }
}

@Composable
private fun WebSocketAnalyticsContent(
    state: WsConnState,
    openedAt: Long,
    endAt: Long?,
    frameTimestamps: List<Long>,
    stats: List<WebSocketDirectionStats>,
    frameCount: Int,
    onViewFrames: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val elapsed = wsElapsedMs(openedAt, endAt)
    val sent = stats.firstOrNull { it.direction == "sent" }
    val received = stats.firstOrNull { it.direction == "received" }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val tone = when (state) {
            WsConnState.Connected -> BannerTone.Success
            WsConnState.Connecting -> BannerTone.Warning
            WsConnState.Failed -> BannerTone.Error
            WsConnState.Closed -> BannerTone.Warning
            WsConnState.Interrupted -> BannerTone.Warning
        }
        val title = when (state) {
            WsConnState.Connected -> "Connected"
            WsConnState.Connecting -> "Connecting…"
            WsConnState.Failed -> "Connection failed"
            WsConnState.Closed -> "Closed"
            WsConnState.Interrupted -> "Interrupted"
        }
        StateBanner(
            tone = tone,
            title = title,
            subtitle = "opened ${wsClock(openedAt)} · ${formatConnDuration(elapsed)}" +
                when {
                    endAt == null -> " ago"
                    // The socket did not close here — this is the last thing captured before the
                    // app went away, and the frames after it, if any, were never recorded.
                    state == WsConnState.Interrupted -> " · app closed, capture ends here"
                    else -> ""
                },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCell(
                label = "Sent",
                value = (sent?.count ?: 0).toString(),
                modifier = Modifier.weight(1f),
                valueSuffix = "frames",
                valueSuffixColor = NetstatColors.TextMuted,
            )
            StatCell(
                label = "Received",
                value = (received?.count ?: 0).toString(),
                modifier = Modifier.weight(1f),
                valueSuffix = "frames",
                valueSuffixColor = NetstatColors.TextMuted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SizeStatCell("Sent", sent?.totalSize ?: 0L, Modifier.weight(1f))
            SizeStatCell("Received", received?.totalSize ?: 0L, Modifier.weight(1f))
        }

        FrameRateCard(
            timestamps = frameTimestamps,
            openedAt = openedAt,
            windowEnd = endAt ?: (openedAt + elapsed),
            live = endAt == null,
        )
        NetstatDrillRow(
            title = "View all $frameCount frames",
            subtitle = "Filters the list to this socket",
                subtitleMono = false,
            onClick = onViewFrames,
        )
        Spacer(Modifier.height(2.dp))
    }
}

/** "1.4 KB" split into a mono value and a de-emphasised unit, as the 2r grid renders it. */
@Composable
private fun SizeStatCell(label: String, bytes: Long, modifier: Modifier = Modifier) {
    val parts = formatSize(bytes).split(" ")
    StatCell(
        label = label,
        value = parts.getOrElse(0) { "0" },
        modifier = modifier,
        valueSuffix = parts.getOrNull(1),
        valueSuffixColor = NetstatColors.TextMuted,
    )
}

@Composable
private fun FrameRateCard(timestamps: List<Long>, openedAt: Long, windowEnd: Long, live: Boolean) {
    // A live socket re-buckets once a second against "now"; a finished one against its last event.
    val series = remember(timestamps, windowEnd / 1_000L) {
        wsFrameRateSeries(timestamps, openedAt, windowEnd)
    }

    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                SectionLabel("Frame rate")
                Spacer(Modifier.weight(1f))
                Text("peak ${series.peakPerSecond}/s", style = NetstatType.Meta.copy(fontSize = 11.5.sp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(58.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                series.bars.forEach { fraction ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(fraction.coerceIn(0.04f, 1f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (fraction >= 0.8f) NetstatColors.Accent else NetstatColors.ChartBar),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(series.windowLabel, style = NetstatType.Meta.copy(fontSize = 11.sp))
                Spacer(Modifier.weight(1f))
                Text(
                    if (live) "now" else wsClock(windowEnd),
                    style = NetstatType.Meta.copy(fontSize = 11.sp),
                )
            }
        }
    }
}

// --- Previews ---

private val previewAnalyticsStats = listOf(
    WebSocketDirectionStats(direction = "sent", count = 14, totalSize = 1_434L),
    WebSocketDirectionStats(direction = "received", count = 27, totalSize = 18_842L),
)

private fun previewFrameTimestamps(openedAt: Long): List<Long> {
    val bursts = listOf(3, 5, 4, 7, 9, 6, 4, 3, 5, 8, 12, 10, 7, 5, 4, 6, 9, 11, 8, 6, 4, 3, 4, 6, 7, 5, 3, 2, 4, 6)
    return bursts.flatMapIndexed { index: Int, count: Int ->
        List(count) { openedAt + index * 6_000L + it * 60L }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 760)
@Composable
private fun WebSocketAnalyticsPreview() {
    val openedAt = System.currentTimeMillis() - 180_000L
    NetstatTheme {
        WebSocketAnalyticsContent(
            state = WsConnState.Connected,
            openedAt = openedAt,
            endAt = null,
            frameTimestamps = previewFrameTimestamps(openedAt),
            stats = previewAnalyticsStats,
            frameCount = 41,
            onViewFrames = {},
        )
    }
}

/** A closed socket captured by an adapter that cannot see control frames — the common case. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 760)
@Composable
private fun WebSocketAnalyticsClosedPreview() {
    val openedAt = 1_712_400_000_000L
    NetstatTheme {
        WebSocketAnalyticsContent(
            state = WsConnState.Closed,
            openedAt = openedAt,
            endAt = openedAt + 186_000L,
            frameTimestamps = previewFrameTimestamps(openedAt),
            stats = previewAnalyticsStats,
            frameCount = 41,
            onViewFrames = {},
        )
    }
}

