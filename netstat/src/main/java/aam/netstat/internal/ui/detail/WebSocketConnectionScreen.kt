package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val WS_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

private val GreenChip = Color(0xFF3F6B54)
private val GreenChipBg = Color(0xFFE7F0EA)
private val NeutralChip = Color(0xFF5A5D66)
private val NeutralChipBg = Color(0xFFE3E1E9)
private val RedactedFg = Color(0xFF8A6100)
private val RedactedBg = Color(0xFFFBE7C0)
private val AccentSubtitle = Color(0xFF3C5070)
private const val REDACTION_SENTINEL = "**"

private fun formatConnDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebSocketConnectionScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onFrameClick: (Long) -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val stats by viewModel.webSocketStats.collectAsState(initial = emptyList())
    val frames by viewModel.webSocketFrames.collectAsState(initial = emptyList())
    val current = detail
    val url = current?.request?.url ?: current?.request?.host
    val closeFrame = frames.firstOrNull { it.closeCode != null }
    val closed = closeFrame != null

    Scaffold(
        containerColor = NetstatColors.Screen,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("WebSocket", style = NetstatType.ScreenTitle)
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "101",
                                style = NetstatType.Badge.copy(fontSize = 10.sp, color = GreenChip),
                                modifier = Modifier.clip(NetstatShapes.Chip).background(GreenChipBg).padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        if (!url.isNullOrBlank()) {
                            Text(url, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = {}) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = NetstatColors.TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
            )
        },
    ) { innerPadding ->
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val openedAt = current.transaction.timestamp
            val durationMs: Long? = when {
                frames.isEmpty() -> null
                closed -> (closeFrame?.timestamp ?: frames.last().timestamp) - openedAt
                else -> frames.last().timestamp - openedAt
            }
            val respHeaders = HeaderParser.parse(current.response?.headers)
            val subprotocol = respHeaders.firstOrNull { it.first.equals("sec-websocket-protocol", ignoreCase = true) }
                ?.second?.joinToString(", ")?.takeIf { it.isNotBlank() }
            val extensions = respHeaders.firstOrNull { it.first.equals("sec-websocket-extensions", ignoreCase = true) }
                ?.second?.joinToString(", ")?.takeIf { it.isNotBlank() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusCard(closed, openedAt, durationMs, stats)
                ViewAllFramesCard(frames.size, onBack)
                HeaderCard(
                    title = "Upgrade request",
                    headers = HeaderParser.parse(current.request?.headers),
                    leadingIcon = Icons.Default.ArrowUpward,
                ) { NeutralMethodChip("GET") }
                HeaderCard(
                    title = "Handshake response",
                    headers = respHeaders,
                    leadingIcon = Icons.Default.ArrowDownward,
                ) { StatusChip("101") }
                if (subprotocol != null || extensions != null) {
                    SubprotocolGrid(subprotocol, extensions)
                }
                LifecycleCard(closeFrame?.closeCode, closeFrame?.closeReason)
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun StatusCard(closed: Boolean, openedAt: Long, durationMs: Long?, stats: List<WebSocketDirectionStats>) {
    val sent = stats.firstOrNull { it.direction == "sent" }?.count ?: 0
    val received = stats.firstOrNull { it.direction == "received" }?.count ?: 0
    val traffic = stats.sumOf { it.totalSize }
    val trafficParts = formatSize(traffic).split(" ")
    val trafficValue = trafficParts.getOrElse(0) { formatSize(traffic) }
    val trafficUnit = trafficParts.getOrNull(1)

    val subtitle = buildString {
        append("opened ")
        append(WS_TIME_FORMAT.format(Instant.ofEpochMilli(openedAt)))
        if (durationMs != null) {
            append(" · ")
            append(formatConnDuration(durationMs))
        }
    }

    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (closed) NetstatColors.TextMuted else NetstatColors.SecureGreen))
            Spacer(Modifier.width(8.dp))
            Text(if (closed) "Closed" else "Connected", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = if (closed) NetstatColors.TextSecondary else NetstatColors.SecureGreen)
            Spacer(Modifier.weight(1f))
            Text(subtitle, style = NetstatType.Meta)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NetstatColors.DividerStrong),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            StatColumn("Sent", sent.toString(), null, Color(0xFF43608F), Modifier.weight(1f))
            StatColumn("Received", received.toString(), null, GreenChip, Modifier.weight(1f))
            StatColumn("Traffic", trafficValue, trafficUnit, NetstatColors.TextPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, unit: String?, valueColor: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier.background(NetstatColors.Screen).padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = NetstatType.StatValueSmall.copy(color = valueColor), maxLines = 1, modifier = Modifier.alignByBaseline())
            if (unit != null) {
                Text(unit, style = NetstatType.Meta.copy(fontSize = 11.sp), maxLines = 1, modifier = Modifier.alignByBaseline())
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(label.uppercase(), style = NetstatType.SectionLabel.copy(fontSize = 10.sp, letterSpacing = 0.5.sp, color = NetstatColors.TextMuted))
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
            Icon(Icons.Default.FilterList, contentDescription = null, tint = NetstatColors.OnAccentContainer, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("View all $frameCount frames", style = NetstatType.CardTitle.copy(color = NetstatColors.OnAccentContainer))
            Spacer(Modifier.height(2.dp))
            Text("Filter the list to this socket", style = NetstatType.Caption.copy(fontSize = 11.5.sp, color = AccentSubtitle))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = NetstatColors.OnAccentContainer, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HeaderCard(
    title: String,
    headers: List<Pair<String, List<String>>>,
    leadingIcon: ImageVector?,
    trailing: @Composable () -> Unit,
) {
    if (headers.isEmpty()) return
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = GreenChip, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(title, style = NetstatType.CardTitle)
            Spacer(Modifier.weight(1f))
            trailing()
        }
        headers.forEach { (name, values) ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
            Row(
                modifier = Modifier.fillMaxWidth().background(NetstatColors.Card).padding(horizontal = 14.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, style = NetstatType.Meta.copy(color = NetstatColors.TextTertiary), modifier = Modifier.width(158.dp))
                val joined = values.joinToString(", ")
                if (joined == REDACTION_SENTINEL) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("••••••••••", style = NetstatType.Meta.copy(color = NetstatColors.TextFaint, letterSpacing = 1.sp))
                        Text(
                            "redacted",
                            style = NetstatType.Chip.copy(fontSize = 10.sp, color = RedactedFg),
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(RedactedBg).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                } else {
                    Text(joined, style = NetstatType.Value.copy(fontSize = 12.sp), modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun NeutralMethodChip(text: String) {
    Text(
        text,
        style = NetstatType.Badge.copy(fontWeight = FontWeight.Medium, color = NeutralChip),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(NeutralChipBg).padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

@Composable
private fun StatusChip(text: String) {
    Text(
        text,
        style = NetstatType.Badge.copy(color = GreenChip),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(GreenChipBg).padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

@Composable
private fun SubprotocolGrid(subprotocol: String?, extensions: String?) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (subprotocol != null) {
            MetaCell("Subprotocol", subprotocol, 13.sp, Modifier.weight(1f))
        }
        if (extensions != null) {
            MetaCell("Extensions", extensions, 12.sp, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MetaCell(label: String, value: String, valueSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier) {
    Column(modifier = modifier.clip(NetstatShapes.Card).background(NetstatColors.Card).padding(horizontal = 14.dp, vertical = 13.dp)) {
        Text(label.uppercase(), style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp))
        Spacer(Modifier.height(5.dp))
        Text(value, style = NetstatType.StatValueSmall.copy(fontSize = valueSize))
    }
}

@Composable
private fun LifecycleCard(closeCode: Int?, closeReason: String?) {
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Schedule, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(if (closeCode != null) "Closed" else "Still open", style = NetstatType.CardTitle.copy(fontSize = 12.5.sp))
                Spacer(Modifier.height(1.dp))
                val subtitle = if (closeCode != null) {
                    "$closeCode" + (closeReason?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
                } else {
                    "Close code & reason appear here on disconnect"
                }
                Text(subtitle, style = NetstatType.Meta.copy(fontSize = 11.sp))
            }
        }
    }
}

// --- Previews ---

private val previewWsStats = listOf(
    WebSocketDirectionStats(direction = "sent", count = 12, totalSize = 4_096L),
    WebSocketDirectionStats(direction = "received", count = 34, totalSize = 102_400L),
)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatusCardOpenPreview() {
    NetstatTheme {
        StatusCard(closed = false, openedAt = 1712400000000L, durationMs = null, stats = previewWsStats)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatusCardClosedPreview() {
    NetstatTheme {
        StatusCard(closed = true, openedAt = 1712400000000L, durationMs = 63_000L, stats = previewWsStats)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ViewAllFramesCardPreview() {
    NetstatTheme { ViewAllFramesCard(frameCount = 46, onClick = {}) }
}
