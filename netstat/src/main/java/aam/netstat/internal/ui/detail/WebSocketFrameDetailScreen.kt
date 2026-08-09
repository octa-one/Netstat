package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.di.webSocketFrameDetailFactory
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.WsDirectionBadge
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.json.JsonDocumentState
import aam.netstat.internal.ui.detail.renderers.BodyView
import aam.netstat.internal.ui.detail.renderers.RAW_LABEL
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FRAME_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())


private fun directionLabel(direction: String): String = when (direction) {
    "sent" -> "Sent"
    "received" -> "Received"
    else -> direction.replaceFirstChar { it.uppercase() }
}

private fun directionArrow(direction: String): ImageVector =
    if (direction.lowercase() in setOf("sent", "send", "outgoing")) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward

private fun opcodeHex(name: String): String? = when (name.lowercase()) {
    "text" -> "0x1"
    "binary" -> "0x2"
    "close" -> "0x8"
    "ping" -> "0x9"
    "pong" -> "0xA"
    else -> null
}

@Composable
internal fun WebSocketFrameDetailScreen(
    frameId: Long,
    onBack: () -> Unit,
    onNavigateToConnection: (Long) -> Unit = {},
) {
    // Prev/next re-target this screen at a sibling frame by swapping the id in place,
    // which re-keys the ViewModel below (self-contained; needs no extra nav route).
    var currentFrameId by rememberSaveable(frameId) { mutableStateOf(frameId) }
    val viewModel: WebSocketFrameDetailViewModel = viewModel(
        key = "ws-frame-$currentFrameId",
        factory = webSocketFrameDetailFactory(currentFrameId),
    )
    val frame by viewModel.frame.collectAsState(initial = null)
    val siblings by viewModel.siblingFrames.collectAsState(initial = emptyList())
    val connectionUrl by viewModel.connectionUrl.collectAsState(initial = null)
    val currentFrame = frame
    val copy = rememberCopyAction()

    val payload by viewModel.payload.collectAsState()
    val payloadText = remember(payload) { payload.bytes?.decodeToString()?.takeIf { it.isNotBlank() } }
    val copyPayload = { payloadText?.let { copy(it, "Payload copied") } }

    val index = siblings.indexOfFirst { it.id == currentFrameId }
    val total = siblings.size
    val prevId = siblings.getOrNull(index - 1)?.id
    val nextId = siblings.getOrNull(index + 1)?.id

    NetstatDetailScaffold(
        title = "Frame",
        subtitle = connectionUrl?.takeIf { it.isNotBlank() },
        onBack = onBack,
        showDivider = false,
        titleBadge = currentFrame?.let { { WsDirectionBadge(it.direction, compact = true) } },
        loading = currentFrame == null,
        actions = {
            IconButton(onClick = { copyPayload() }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy payload", tint = NetstatColors.TextSecondary)
            }
        },
        bottomBar = {
            if (currentFrame != null && total > 0) {
                FrameNavigatorBar(
                    index = index,
                    total = total,
                    direction = currentFrame.direction,
                    prevEnabled = prevId != null,
                    nextEnabled = nextId != null,
                    onPrev = { prevId?.let { currentFrameId = it } },
                    onNext = { nextId?.let { currentFrameId = it } },
                )
            }
        },
    ) { innerPadding ->
        if (currentFrame != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FrameGrid(currentFrame)

                currentFrame.closeCode?.let { code ->
                    NetstatCard(modifier = Modifier.fillMaxWidth()) {
                        CardLabelText("Close")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$code" + (currentFrame.closeReason?.let { " · $it" } ?: ""),
                            style = NetstatType.StatValueSmall.copy(fontSize = 14.sp),
                        )
                    }
                }

                val wsRole = methodColors("WS")
                NetstatDrillRow(
                    title = "Connection",
                    onClick = { onNavigateToConnection(currentFrame.transactionId) },
                    icon = Icons.AutoMirrored.Filled.ShowChart,
                    iconTint = wsRole.content,
                    iconBg = wsRole.container,
                    subtitle = "${connectionUrl?.takeIf { it.isNotBlank() } ?: "WebSocket"} · $total frames",
                )

                PayloadCard(
                    payload = payload,
                    state = viewModel.view,
                    json = viewModel.json,
                    onCopy = { copyPayload() },
                    copyEnabled = payloadText != null,
                    // 1n gives the payload the rest of the screen and lets it scroll itself.
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FrameGrid(frame: WebSocketFrameRecord) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatCell(
            label = "Direction",
            value = directionLabel(frame.direction),
            modifier = Modifier.weight(1f),
            valueColor = wsDirectionColors(frame.direction).content,
            valueFontSize = 15.sp,
            valueFontFamily = FontFamily.Default,
            leadingIcon = directionArrow(frame.direction),
        )
        val opcodeName = frame.opcode.lowercase()
        StatCell(
            label = "Opcode",
            value = opcodeName,
            modifier = Modifier.weight(1f),
            valueFontSize = 15.sp,
            valueSuffix = opcodeHex(opcodeName),
            valueSuffixColor = NetstatColors.TextMuted,
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatCell("Size", formatSize(frame.payloadSize), Modifier.weight(1f), valueFontSize = 15.sp)
        StatCell("Time", FRAME_TIME_FORMAT.format(Instant.ofEpochMilli(frame.timestamp)), Modifier.weight(1f), valueFontSize = 14.sp)
    }
}

/**
 * 1n's payload pane: the shared body stack, not a private renderer. [resolveBodyViews] picks the
 * view (a host-registered [aam.netstat.api.BodyRenderer] first, then JSON/Image/Form/XML, then Raw
 * or — for a binary frame — Hex) and [BodySection] draws it, so frames get the same JSON tree,
 * hex dump and large-payload handling as HTTP bodies.
 */
@Composable
private fun PayloadCard(
    payload: BodyPayload,
    state: BodyViewState,
    json: JsonDocumentState,
    onCopy: () -> Unit,
    copyEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val bytes = payload.bytes
    val views = payload.views
    LaunchedEffect(views) {
        state.defaultView(views.firstOrNull()?.label)
        state.reconcileView(views.map { it.label })
    }
    val view = views.firstOrNull { it.label == state.selectedLabel } ?: views.firstOrNull()

    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        // Tight vertical padding: the 40dp copy target sets this row's height (design keeps ~46dp).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (copyEnabled) 3.dp else 14.dp, top = 3.dp, bottom = 3.dp)
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Payload", style = NetstatType.CardTitle)
            if (view != null && bytes != null) {
                Spacer(Modifier.width(8.dp))
                Pill(
                    view.label.uppercase(),
                    RolePalette.Green,
                    fontSize = 11.sp,
                    radius = 8.dp,
                    horizontal = 8.dp,
                    vertical = 2.dp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.weight(1f))
            if (copyEnabled) {
                CopyIconButton(contentDescription = "Copy payload", onClick = onCopy)
            }
        }
        CardRowDivider()
        BodySection(
            view = view ?: BodyView(RAW_LABEL, null),
            bytes = bytes,
            file = payload.file,
            state = state,
            json = json,
            modifier = Modifier.weight(1f),
            emptyTitle = "Empty payload",
            emptyMessage = "This frame carried no payload.",
        )
    }
}

@Composable
private fun FrameNavigatorBar(
    index: Int,
    total: Int,
    direction: String,
    prevEnabled: Boolean,
    nextEnabled: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(NetstatColors.Screen)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.DividerStrong))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrev, enabled = prevEnabled, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous frame",
                    tint = if (prevEnabled) NetstatColors.TextSecondary else NetstatColors.Outline,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                "Frame ${index + 1} / $total · ${direction.lowercase()}",
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontFamily = MonoFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = NetstatColors.TextTertiary,
            )
            IconButton(onClick = onNext, enabled = nextEnabled, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next frame",
                    tint = if (nextEnabled) NetstatColors.TextSecondary else NetstatColors.Outline,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CardLabelText(text: String) {
    Text(text.uppercase(), style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp))
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun WebSocketFrameGridPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen).padding(14.dp)) {
            FrameGrid(PreviewData.wsFrame)
        }
    }
}
