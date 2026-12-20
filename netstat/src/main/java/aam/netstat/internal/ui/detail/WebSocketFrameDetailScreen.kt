package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.di.webSocketFrameDetailFactory
import aam.netstat.internal.ui.common.CardHeaderDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatSearchLayer
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StatRow
import aam.netstat.internal.ui.common.WsDirectionBadge
import aam.netstat.internal.ui.common.aboveSystemBottom
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.renderers.BodyView
import aam.netstat.internal.ui.detail.renderers.RAW_LABEL
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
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
    val viewModel: WebSocketFrameDetailViewModel = viewModel(
        key = "ws-frame-$frameId",
        factory = webSocketFrameDetailFactory(frameId),
    )
    val frameState by viewModel.frame.collectAsState()
    val messageCount by viewModel.messageCount.collectAsState()
    val connectionUrl by viewModel.connectionUrl.collectAsState()
    val knownWords by viewModel.words.collectAsState()
    val words = knownWords ?: ConnectionWords.of(null)
    val currentFrame = (frameState as? FrameState.Present)?.frame
    val copy = rememberCopyAction()

    val payload by viewModel.payload.collectAsState()
    val payloadText = remember(payload) { payload.bytes?.decodeToString()?.takeIf { it.isNotBlank() } }
    val copyPayload = { payloadText?.let { copy(it) } }

    val state = viewModel.view
    val views = payload.views
    // Once the payload has loaded, its first view is the default — unless the user already picked one.
    LaunchedEffect(views) { state.defaultView(views.firstOrNull()?.label) }
    val view = payload.viewFor(state.selectedLabel)
    val canSearch = payload.bytes != null && view?.supportsSearch() == true
    val searchActive = state.searchOpen && canSearch

    NetstatDetailScaffold(
        title = words.message.replaceFirstChar { it.uppercase() },
        subtitle = connectionUrl?.takeIf { it.isNotBlank() },
        onBack = onBack,
        titleBadge = currentFrame?.let { { WsDirectionBadge(it.direction) } },
        loading = frameState == FrameState.Loading || (currentFrame != null && knownWords == null),
        // Lifted above the floating search card / FAB, as on the body screen.
        snackbarModifier = Modifier.padding(bottom = if (searchActive) 120.dp else 84.dp),
        actions = {
            IconButton(onClick = { copyPayload() }, enabled = payloadText != null) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy payload", tint = NetstatColors.TextSecondary)
            }
        },
    ) { innerPadding ->
        if (frameState == FrameState.Gone) {
            // Cleared while open (the capture was cleared, the socket deleted): say so and offer
            // the way out, instead of a spinner waiting for a row that will never come back.
            EmptyBodyState(
                title = "This ${words.message} is gone",
                message = "It was deleted after this screen opened — the capture was cleared or its ${words.thing} was deleted.",
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        }
        if (currentFrame != null && knownWords != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    // So the search card's keyboard padding adds the IME only, not what the
                    // Scaffold already put under this box.
                    .consumeWindowInsets(innerPadding),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // The payload card scrolls inside itself and ends here, so it is the card
                        // that clears the navigation bar.
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // While searching the payload is the subject: the metadata above it steps aside,
                    // as the body screen collapses its headers, so the keyboard leaves it some room.
                    if (!searchActive) {
                        FrameGrid(currentFrame, words)

                        currentFrame.closeCode?.let { code ->
                            NetstatCard(modifier = Modifier.fillMaxWidth()) {
                                CardLabelText("Close")
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    if (words.isWebSocket) wsCloseLabel(code, currentFrame.closeReason) else "$code",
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
                            subtitle = listOfNotNull(
                                connectionUrl?.takeIf { it.isNotBlank() } ?: words.title,
                                messageCount?.let(words::count),
                            ).joinToString(" · "),
                        )
                    }

                    PayloadCard(
                        payload = payload,
                        words = words,
                        view = view,
                        state = state,
                        documents = viewModel.documents,
                        onCopy = { copyPayload() },
                        copyEnabled = payloadText != null,
                        bottomInset = if (searchActive) SearchBarInset else 0.dp,
                        // 1n gives the payload the rest of the screen and lets it scroll itself.
                        modifier = Modifier.weight(1f),
                    )
                }

                if (canSearch) {
                    NetstatSearchLayer(
                        expanded = searchActive,
                        onExpand = { state.openSearch() },
                        contentDescription = "Search payload",
                        modifier = Modifier.align(Alignment.BottomCenter).aboveSystemBottom(),
                    ) { focusRequester ->
                        BodySearchBar(
                            query = state.query,
                            onQueryChange = { state.updateQuery(it) },
                            matchCount = state.matchCount,
                            currentMatchIndex = state.currentMatchIndex,
                            options = state.options,
                            onOptionsChange = { state.updateOptions(it) },
                            onPrev = { state.previousMatch() },
                            onNext = { state.nextMatch() },
                            onClose = { state.closeSearch() },
                            focusRequester = focusRequester,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FrameGrid(frame: WebSocketFrameRecord, words: ConnectionWords = ConnectionWords.of(null)) {
    // Its own column: emitted straight into the screen's spacedBy(12) column, the spacer between
    // the rows added to that gap and the grid opened up vertically.
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatRow { cell ->
            StatCell(
                label = "Direction",
                value = directionLabel(frame.direction),
                modifier = cell,
                valueColor = wsDirectionColors(frame.direction).content,
                valueFontSize = 15.sp,
                valueFontFamily = FontFamily.Default,
                leadingIcon = directionArrow(frame.direction),
            )
            val opcodeName = frame.opcode.lowercase()
            if (words.isWebSocket) {
                StatCell(
                    label = "Opcode",
                    value = opcodeName,
                    modifier = cell,
                    valueFontSize = 15.sp,
                    valueSuffix = opcodeHex(opcodeName),
                    valueSuffixColor = NetstatColors.TextMuted,
                )
            } else {
                // No opcodes outside a WebSocket: what the host called the message, else its payload kind.
                StatCell(
                    label = if (frame.gqlType != null) "Type" else "Payload",
                    value = frame.gqlType ?: opcodeName,
                    modifier = cell,
                    valueFontSize = 15.sp,
                )
            }
        }
        // What the message is about — a topic, an operation — when it says.
        if (!words.isWebSocket && frame.gqlOperationName != null) {
            StatCell("Name", frame.gqlOperationName, Modifier.fillMaxWidth(), valueFontSize = 14.sp)
        }
        StatRow { cell ->
            StatCell("Size", formatSize(frame.payloadSize), cell, valueFontSize = 15.sp)
            StatCell("Time", FRAME_TIME_FORMAT.format(Instant.ofEpochMilli(frame.timestamp)), cell, valueFontSize = 14.sp)
        }
    }
}

/**
 * 1n's payload pane: the shared body stack, not a private renderer. [resolveBodyViews] picks the
 * views (a host-registered [aam.netstat.api.BodyRenderer] first, then JSON/Image/Form/XML, then Raw
 * or — for a binary frame — Hex) and the body screen's own pieces draw them: the same view pills
 * and wrap button ([ViewToggleRow]), the same [BodySection], the same search. A frame is a body
 * without headers, and reading one should not be a lesser experience than reading a response.
 */
@Composable
private fun PayloadCard(
    payload: BodyPayload,
    words: ConnectionWords,
    view: BodyView?,
    state: BodyViewState,
    documents: BodyDocuments,
    onCopy: () -> Unit,
    copyEnabled: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val bytes = payload.bytes
    val views = payload.views

    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        CardSectionHeader(
            title = "Payload",
            badge = {
                if (bytes != null) {
                    Text(formatSize(bytes.size.toLong()), style = NetstatType.Meta.copy(fontSize = 11.sp))
                }
            },
            action = if (copyEnabled) {
                { CopyIconButton(contentDescription = "Copy payload", onClick = onCopy) }
            } else {
                null
            },
        )
        // Not a [NetstatSectionCard]: what hangs under this header is one body view that takes the
        // rest of the card by weight, not a list of rows.
        CardHeaderDivider()
        if (bytes != null && view != null) {
            ViewToggleRow(
                views = views,
                otherViews = payload.otherViews,
                selected = view.label,
                onSelect = { state.selectView(it) },
                showWrap = view.supportsWrap(),
                wrapLines = state.wrapLines,
                onToggleWrap = { state.toggleWrap() },
            )
        }
        BodySection(
            view = view ?: BodyView(RAW_LABEL, null),
            bytes = bytes,
            file = payload.file,
            state = state,
            documents = documents,
            modifier = Modifier.weight(1f),
            bottomInset = bottomInset,
            emptyTitle = "Empty payload",
            emptyMessage = "This ${words.message} carried no payload.",
        )
    }
}

@Composable
private fun CardLabelText(text: String) {
    Text(text.uppercase(), style = NetstatType.SectionLabel)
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
