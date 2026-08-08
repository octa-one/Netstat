package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketFrameEntity
import aam.netstat.internal.di.webSocketFrameDetailFactory
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FRAME_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

private val ConnectionIconBg = Color(0xFFE1EFEF)
private val ConnectionIconFg = Color(0xFF35696B)
private val BadgeFg = Color(0xFF3F6B54)
private val BadgeBg = Color(0xFFE7F0EA)
private val CodeLineHeight = 22.sp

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

@OptIn(ExperimentalMaterial3Api::class)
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
    val clipboard = LocalClipboardManager.current

    val payloadText = remember(currentFrame?.id) {
        currentFrame?.let { f ->
            (f.payloadRef?.let { ref -> viewModel.getBodyBytes(ref)?.decodeToString() } ?: f.payloadPreview)
                ?.takeIf { it.isNotBlank() }
        }
    }
    val copyPayload = { payloadText?.let { clipboard.setText(AnnotatedString(it)) } }

    val index = siblings.indexOfFirst { it.id == currentFrameId }
    val total = siblings.size
    val prevId = siblings.getOrNull(index - 1)?.id
    val nextId = siblings.getOrNull(index + 1)?.id

    Scaffold(
        containerColor = NetstatColors.Screen,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Frame", style = NetstatType.ScreenTitle)
                            currentFrame?.let {
                                Spacer(Modifier.width(8.dp))
                                DirectionBadge(it.direction)
                            }
                        }
                        connectionUrl?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { copyPayload() }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy payload", tint = NetstatColors.TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
            )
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
        if (currentFrame == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 14.dp),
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

                ConnectionRow(connectionUrl, total) { onNavigateToConnection(currentFrame.transactionId) }

                PayloadCard(payloadText, currentFrame.opcode, onCopy = { copyPayload() })
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun FrameGrid(frame: WebSocketFrameEntity) {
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
        OpcodeCell(frame.opcode, Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatCell("Size", formatSize(frame.payloadSize), Modifier.weight(1f), valueFontSize = 15.sp)
        StatCell("Time", FRAME_TIME_FORMAT.format(Instant.ofEpochMilli(frame.timestamp)), Modifier.weight(1f), valueFontSize = 14.sp)
    }
}

@Composable
private fun OpcodeCell(opcode: String, modifier: Modifier) {
    val name = opcode.lowercase()
    val hex = opcodeHex(name)
    Column(
        modifier = modifier
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text("OPCODE", style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp))
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(name, style = NetstatType.StatValueSmall, maxLines = 1, modifier = Modifier.alignByBaseline())
            if (hex != null) {
                Text(" $hex", style = NetstatType.Meta, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
        }
    }
}

@Composable
private fun ConnectionRow(url: String?, frameCount: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(ConnectionIconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, tint = ConnectionIconFg, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Connection", style = NetstatType.CardTitle)
            Spacer(Modifier.height(2.dp))
            Text(
                "${url?.takeIf { it.isNotBlank() } ?: "WebSocket"} · $frameCount frames",
                style = NetstatType.Meta.copy(fontSize = 11.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun PayloadCard(payloadText: String?, opcode: String, onCopy: () -> Unit) {
    val prettyLines = remember(payloadText) { payloadText?.let { prettyJsonLines(it) } }
    val isJson = prettyLines != null
    val lines = prettyLines ?: payloadText?.split("\n") ?: emptyList()
    val badge = when {
        isJson -> "JSON"
        opcode.lowercase() == "binary" -> "BINARY"
        else -> "TEXT"
    }
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Payload", style = NetstatType.CardTitle)
            if (payloadText != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    badge,
                    style = NetstatType.Badge.copy(fontWeight = FontWeight.Medium, color = BadgeFg),
                    modifier = Modifier.clip(NetstatShapes.Chip).background(BadgeBg).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (payloadText != null) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy payload",
                    tint = NetstatColors.TextMuted,
                    modifier = Modifier.size(18.dp).clickable(onClick = onCopy),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        if (lines.isEmpty()) {
            Text(
                "Empty payload",
                style = NetstatType.Body.copy(color = NetstatColors.TextMuted),
                modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen).padding(horizontal = 14.dp, vertical = 12.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NetstatColors.Screen)
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 10.dp),
            ) {
                lines.forEachIndexed { i, line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${i + 1}",
                            modifier = Modifier.width(34.dp).padding(end = 12.dp),
                            textAlign = TextAlign.End,
                            style = NetstatType.LineNumber.copy(lineHeight = CodeLineHeight),
                        )
                        Text(
                            if (isJson) highlightJsonLine(line) else AnnotatedString(line),
                            style = NetstatType.Code.copy(lineHeight = CodeLineHeight),
                            softWrap = false,
                        )
                    }
                }
            }
        }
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
private fun DirectionBadge(direction: String) {
    val role = wsDirectionColors(direction)
    Text(
        if (direction == "sent") "SENT" else "RECV",
        style = NetstatType.Badge.copy(fontSize = 10.sp, color = role.content),
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(role.container).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun CardLabelText(text: String) {
    Text(text.uppercase(), style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp))
}

/** Pretty-prints a JSON payload into indented lines, or null when it isn't JSON. */
private fun prettyJsonLines(text: String): List<String>? {
    val trimmed = text.trim()
    return try {
        val pretty = when {
            trimmed.startsWith("{") -> org.json.JSONObject(trimmed).toString(2)
            trimmed.startsWith("[") -> org.json.JSONArray(trimmed).toString(2)
            else -> return null
        }
        pretty.split("\n")
    } catch (_: Exception) {
        null
    }
}

/** Lightweight per-line JSON colorizer using the design's [CodeSyntax] palette. */
private fun highlightJsonLine(line: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = line.length
    while (i < n) {
        val ch = line[i]
        when {
            ch == '"' -> {
                val start = i
                i++
                while (i < n) {
                    val c = line[i]
                    i++
                    if (c == '\\' && i < n) {
                        i++
                    } else if (c == '"') {
                        break
                    }
                }
                var j = i
                while (j < n && line[j] == ' ') j++
                val isKey = j < n && line[j] == ':'
                pushStyle(SpanStyle(color = if (isKey) CodeSyntax.Key else CodeSyntax.StringVal))
                append(line.substring(start, i))
                pop()
            }
            ch.isDigit() || (ch == '-' && i + 1 < n && line[i + 1].isDigit()) -> {
                val start = i
                i++
                while (i < n && (line[i].isDigit() || line[i] == '.' || line[i] == 'e' || line[i] == 'E' || line[i] == '+' || line[i] == '-')) i++
                pushStyle(SpanStyle(color = CodeSyntax.Number))
                append(line.substring(start, i))
                pop()
            }
            line.startsWith("true", i) || line.startsWith("false", i) -> {
                val kw = if (line.startsWith("true", i)) "true" else "false"
                pushStyle(SpanStyle(color = CodeSyntax.Bool))
                append(kw)
                pop()
                i += kw.length
            }
            line.startsWith("null", i) -> {
                pushStyle(SpanStyle(color = CodeSyntax.NullVal))
                append("null")
                pop()
                i += 4
            }
            else -> {
                pushStyle(SpanStyle(color = CodeSyntax.Punct))
                append(ch)
                pop()
                i++
            }
        }
    }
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
