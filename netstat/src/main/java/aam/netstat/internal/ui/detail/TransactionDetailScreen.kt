package aam.netstat.internal.ui.detail

import android.net.Uri
import aam.netstat.internal.data.db.ConnectionPhase
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.TagChip
import aam.netstat.internal.ui.common.formatHttpProtocol
import aam.netstat.internal.ui.common.formatTlsVersion
import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.detail.cookies.CookieParser
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.list.formatDuration
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.TimingColors
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
internal fun TransactionDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onNavigateToCookies: (Long) -> Unit = {},
    onNavigateToBody: (type: String) -> Unit = {},
    onNavigateToTls: () -> Unit = {},
    onNavigateToQueryParams: () -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    var showExportSheet by remember { mutableStateOf(false) }

    DetailScaffold(
        detail = detail,
        onBack = onBack,
        onNavigateToBody = onNavigateToBody,
        onNavigateToTls = onNavigateToTls,
        onNavigateToCookies = { onNavigateToCookies(transactionId) },
        onNavigateToQueryParams = onNavigateToQueryParams,
        onExport = { showExportSheet = true },
        onAddTag = viewModel::addTag,
    )

    if (showExportSheet) {
        ExportSheet(
            transactionIds = listOf(transactionId),
            onDismiss = { showExportSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScaffold(
    detail: TransactionDetail?,
    onBack: () -> Unit,
    onNavigateToBody: (type: String) -> Unit,
    onNavigateToTls: () -> Unit,
    onNavigateToCookies: () -> Unit,
    onNavigateToQueryParams: () -> Unit,
    onExport: () -> Unit,
    onAddTag: (String) -> Unit = {},
) {
    val isFailed = detail?.transaction?.status == "failed"
    Scaffold(
        containerColor = NetstatColors.Screen,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                if (isFailed) "Request" else "Transaction",
                                style = NetstatType.ScreenTitle,
                            )
                            val sub = detail?.request?.let { "${it.method} ${it.path}" } ?: ""
                            if (sub.isNotBlank()) {
                                Text(sub, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                        }
                    },
                    actions = {
                        if (isFailed) {
                            var menuOpen by remember { mutableStateOf(false) }
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More", tint = NetstatColors.TextSecondary)
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Export HAR") },
                                    onClick = { menuOpen = false; onExport() },
                                )
                            }
                        } else {
                            IconButton(onClick = onExport) {
                                Icon(Icons.Default.Share, contentDescription = "Export", tint = NetstatColors.TextSecondary)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
                )
                // 1dp divider directly under the app bar — success layout only (1d).
                if (detail != null && !isFailed) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEAE9F0)))
                }
            }
        },
    ) { innerPadding ->
        if (detail == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            DetailBody(
                detail = detail,
                modifier = Modifier.padding(innerPadding),
                onNavigateToBody = onNavigateToBody,
                onNavigateToTls = onNavigateToTls,
                onNavigateToCookies = onNavigateToCookies,
                onNavigateToQueryParams = onNavigateToQueryParams,
                onExport = onExport,
                onAddTag = onAddTag,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailBody(
    detail: TransactionDetail,
    modifier: Modifier = Modifier,
    onNavigateToBody: (type: String) -> Unit,
    onNavigateToTls: () -> Unit,
    onNavigateToCookies: () -> Unit,
    onNavigateToQueryParams: () -> Unit,
    onExport: () -> Unit,
    onAddTag: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val request = detail.request
    val response = detail.response
    val status = detail.transaction.status
    val isFailed = status == "failed"

    val reqHeaderCount = remember(request?.headers) { HeaderParser.parse(request?.headers).size }
    val respHeaderCount = remember(response?.headers) { HeaderParser.parse(response?.headers).size }
    val queryParamCount = remember(request?.url) {
        try {
            val url = request?.url ?: ""
            if ("?" in url) Uri.parse(url).queryParameterNames.size else 0
        } catch (_: Exception) { 0 }
    }
    val cookieCount = remember(detail) {
        CookieParser.parseCookieHeader(request?.headers).size +
            CookieParser.parseSetCookieHeaders(response?.headers).size
    }

    var showAddTag by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isFailed) {
            // 1L order: error banner → what-to-check → URL → stat grid → timing → action
            ErrorBannerCard(
                errorType = detail.transaction.errorType,
                errorMessage = detail.transaction.errorMessage,
            )
            WhatToCheckCard(detail.transaction.errorType)
            request?.url?.let { url -> RequestUrlCard(url, showCopy = false) }

            // Real measured duration of the failed call (the error interceptor records durationMs
            // on the empty response); fall back to summed reached phases only if that's missing.
            val failedAfter = response?.durationMs?.takeIf { it > 0 }
                ?: detail.timing?.let { t -> reachedMs(t).takeIf { it > 0 } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCell(
                    "Method",
                    request?.method ?: "-",
                    Modifier.weight(1f),
                    valueColor = methodColors(request?.method).content,
                )
                StatCell(
                    "Failed after",
                    failedAfter?.let { formatDuration(it) } ?: "—",
                    Modifier.weight(1f),
                    valueFontSize = 15.sp,
                )
            }

            detail.timing?.let { t ->
                t.failedPhase?.let { phase -> FailedTimingCard(t, phase) }
            }

            PillButton(
                text = "Copy error",
                filled = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val msg = listOfNotNull(detail.transaction.errorType, detail.transaction.errorMessage).joinToString(": ")
                    clipboard.setText(AnnotatedString(msg))
                },
            )
        } else {
            // 1d order: URL → stat grid → request → response → timing → security → … → tags → action
            request?.url?.let { url -> RequestUrlCard(url, showCopy = true) }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val code = response?.statusCode
                    StatCell(
                        "Status",
                        code?.toString() ?: "···",
                        Modifier.weight(1f),
                        valueColor = statusColors(code, status).content,
                        valueSuffix = code?.let { httpReasonPhrase(it) }?.takeIf { it.isNotEmpty() },
                    )
                    StatCell(
                        "Method",
                        request?.method ?: "-",
                        Modifier.weight(1f),
                        valueColor = methodColors(request?.method).content,
                    )
                }
                // Any code except plain 200: one-line meaning, directly under the Status cell.
                response?.statusCode?.takeIf { it != 200 }?.let { code ->
                    Text(
                        HttpCodeExplanations.summary(code),
                        style = NetstatType.Body.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = statusColors(code, status).content,
                        ),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCell("Protocol", formatHttpProtocol(response?.httpProtocol), Modifier.weight(1f), valueFontSize = 15.sp)
                    val durationText = response?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it) } ?: "—"
                    StatCell("Duration", durationText, Modifier.weight(1f), valueFontSize = 15.sp)
                }
            }

            // Request card
            DrillCard(
                icon = Icons.Default.ArrowUpward,
                iconTint = Color(0xFF1652C9),
                iconBg = Color(0xFFDDE9FF),
                title = "Request",
                badgeText = request?.contentType?.let(::shortContentType),
                badgeContent = Color(0xFF1652C9),
                badgeContainer = Color(0xFFDDE9FF),
                meta = "$reqHeaderCount hdrs" + (request?.size?.takeIf { it > 0 }?.let { " · ${formatSize(it)}" } ?: ""),
                preview = request?.bodyPreview,
                onClick = { onNavigateToBody("request") },
            )

            // Response card
            if (response != null) {
                DrillCard(
                    icon = Icons.Default.ArrowDownward,
                    iconTint = NetstatColors.SecureGreen,
                    iconBg = NetstatColors.SecureContainer,
                    title = "Response",
                    badgeText = response.contentType?.let(::shortContentType),
                    badgeContent = NetstatColors.SecureGreen,
                    badgeContainer = NetstatColors.SecureContainer,
                    meta = "$respHeaderCount hdrs" + (response.size.takeIf { it > 0 }?.let { " · ${formatSize(it)}" } ?: ""),
                    preview = response.bodyPreview,
                    onClick = { onNavigateToBody("response") },
                )
            }

            // Timing breakdown (only phases with real measurements)
            detail.timing?.let { t ->
                val phases = timingPhases(t)
                if (phases.isNotEmpty()) {
                    val total = response?.durationMs?.takeIf { it > 0 } ?: phases.sumOf { it.ms }
                    TimingBreakdownCard(phases, total)
                }
            }

            // Security card
            response?.tlsVersion?.let { tls ->
                DrillCard(
                    icon = Icons.Default.VerifiedUser,
                    iconTint = NetstatColors.SecureGreen,
                    iconBg = NetstatColors.SecureContainer,
                    title = "Security",
                    badgeText = "Valid",
                    badgeContent = NetstatColors.SecureGreen,
                    badgeContainer = NetstatColors.SecureContainer,
                    badgeMono = false,
                    preview = tlsSummary(tls, response.cipherSuite, request?.host),
                    onClick = onNavigateToTls,
                )
            }

            // Cookies
            if (cookieCount > 0) {
                DrillCard(
                    icon = Icons.Default.Cookie,
                    iconTint = Color(0xFF7A6636),
                    iconBg = Color(0xFFF2ECDF),
                    title = "Cookies",
                    meta = "$cookieCount cookies",
                    onClick = onNavigateToCookies,
                )
            }

            // Query params
            if (queryParamCount > 0) {
                DrillCard(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    iconTint = NetstatColors.Accent,
                    iconBg = NetstatColors.AccentContainer,
                    title = "Query parameters",
                    meta = "$queryParamCount params",
                    onClick = onNavigateToQueryParams,
                )
            }

            // Tags (always shown so the "+ Add tag" affordance is present)
            NetstatCard(modifier = Modifier.fillMaxWidth()) {
                CardLabel("Tags")
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    detail.tags.forEach { TagChip(it) }
                    AddTagChip(onClick = { showAddTag = true })
                }
            }

            PillButton(text = "Export HAR", filled = true, modifier = Modifier.fillMaxWidth(), onClick = onExport)
        }
        Spacer(Modifier.height(4.dp))
    }

    if (showAddTag) {
        AddTagDialog(
            onAdd = { onAddTag(it); showAddTag = false },
            onDismiss = { showAddTag = false },
        )
    }
}

@Composable
private fun RequestUrlCard(url: String, showCopy: Boolean) {
    val clipboard = LocalClipboardManager.current
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row {
            Column(Modifier.weight(1f)) {
                CardLabel("Request URL")
                Spacer(Modifier.height(6.dp))
                Text(url, style = NetstatType.Value.copy(lineHeight = 20.sp))
            }
            if (showCopy) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy URL",
                    tint = NetstatColors.TextSecondary,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .size(20.dp)
                        .clickable { clipboard.setText(AnnotatedString(url)) },
                )
            }
        }
    }
}

@Composable
private fun CardLabel(text: String) {
    // Intentionally not the shared SectionLabel(text) wrapper: this label tracks at 0.6sp,
    // whereas NetstatType.SectionLabel is 0.7sp — kept exact to preserve the 1d/1L rendering.
    Text(
        text = text.uppercase(),
        style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp),
    )
}

@Composable
private fun DrillCard(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    onClick: () -> Unit,
    badgeText: String? = null,
    badgeContent: Color = Color(0xFF1652C9),
    badgeContainer: Color = Color(0xFFDDE9FF),
    badgeMono: Boolean = true,
    meta: String? = null,
    preview: String? = null,
) {
    NetstatCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = NetstatType.CardTitle)
                    if (badgeText != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            badgeText,
                            fontFamily = if (badgeMono) MonoFamily else null,
                            fontSize = if (badgeMono) 10.sp else 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = badgeContent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(badgeContainer)
                                .padding(horizontal = if (badgeMono) 7.dp else 8.dp, vertical = 2.dp),
                        )
                    }
                    if (meta != null) {
                        Spacer(Modifier.weight(1f))
                        Text(meta, style = NetstatType.Meta.copy(fontSize = 11.sp))
                    }
                }
                if (preview != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        preview,
                        style = NetstatType.Meta.copy(fontSize = 11.5.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(20.dp))
        }
    }
}

private class TimingPhase(val label: String, val ms: Long, val color: Color)

private fun timingPhases(t: TransactionTimingEntity): List<TimingPhase> = buildList {
    t.dnsMs?.let { add(TimingPhase("DNS lookup", it, TimingColors.Dns)) }
    t.tcpMs?.let { add(TimingPhase("TCP connect", it, TimingColors.Tcp)) }
    t.tlsMs?.let { add(TimingPhase("TLS handshake", it, TimingColors.Tls)) }
    t.ttfbMs?.let { add(TimingPhase("Waiting (TTFB)", it, TimingColors.Ttfb)) }
    t.transferMs?.let { add(TimingPhase("Content transfer", it, TimingColors.Transfer)) }
}

private fun reachedMs(t: TransactionTimingEntity): Long =
    listOfNotNull(t.dnsMs, t.tcpMs, t.tlsMs, t.ttfbMs, t.transferMs).sum()

@Composable
private fun TimingBreakdownCard(phases: List<TimingPhase>, totalMs: Long) {
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Timing breakdown", style = NetstatType.CardTitle)
            Text("$totalMs ms", style = NetstatType.Value.copy(fontWeight = FontWeight.Bold))
        }
        Spacer(Modifier.height(13.dp))
        Row(
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)),
        ) {
            phases.forEach { p ->
                Box(Modifier.fillMaxHeight().weight(p.ms.coerceAtLeast(1L).toFloat()).background(p.color))
            }
        }
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            phases.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(p.color))
                    Spacer(Modifier.width(9.dp))
                    Text(p.label, style = NetstatType.Body.copy(fontSize = 12.5.sp))
                    Spacer(Modifier.weight(1f))
                    Text("${p.ms} ms", style = NetstatType.Value.copy(fontSize = 12.5.sp, color = NetstatColors.TextSecondary))
                }
            }
        }
    }
}

/** The phases the failed-timing progress bar is divided into; REQUEST has no bar segment. */
private val FAILED_PHASE_ORDER = listOf(
    ConnectionPhase.DNS, ConnectionPhase.TCP, ConnectionPhase.TLS,
    ConnectionPhase.TTFB, ConnectionPhase.TRANSFER,
)

private fun phaseFullLabel(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DNS -> "DNS lookup"
    ConnectionPhase.TCP -> "TCP connect"
    ConnectionPhase.TLS -> "TLS handshake"
    ConnectionPhase.REQUEST -> "Sending request"
    ConnectionPhase.TTFB -> "Waiting (TTFB)"
    ConnectionPhase.TRANSFER -> "Content transfer"
}

private fun phaseShortLabel(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DNS -> "DNS"
    ConnectionPhase.TCP -> "TCP"
    ConnectionPhase.TLS -> "TLS"
    ConnectionPhase.REQUEST -> "request"
    ConnectionPhase.TTFB -> "TTFB"
    ConnectionPhase.TRANSFER -> "transfer"
}

private fun phaseDisplay(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DNS -> "DNS"
    ConnectionPhase.TCP -> "TCP"
    ConnectionPhase.TLS -> "TLS"
    ConnectionPhase.REQUEST -> "Request"
    ConnectionPhase.TTFB -> "TTFB"
    ConnectionPhase.TRANSFER -> "Transfer"
}

/** Measured duration for [phase], or null if the phase never completed (skipped or failed). */
private fun TransactionTimingEntity.msFor(phase: ConnectionPhase): Long? = when (phase) {
    ConnectionPhase.DNS -> dnsMs
    ConnectionPhase.TCP -> tcpMs
    ConnectionPhase.TLS -> tlsMs
    ConnectionPhase.REQUEST -> null
    ConnectionPhase.TTFB -> ttfbMs
    ConnectionPhase.TRANSFER -> transferMs
}

@Composable
private fun FailedTimingCard(timing: TransactionTimingEntity, failedPhase: ConnectionPhase) {
    // A phase was reached iff it has a measured duration — chronological position can't tell,
    // because pooled connections skip DNS/TCP/TLS entirely.
    val reached = FAILED_PHASE_ORDER.filter { it != failedPhase && timing.msFor(it) != null }
    val notReached = FAILED_PHASE_ORDER.filter { it != failedPhase && timing.msFor(it) == null }
    val reachedFraction = ((reached.size + 1).toFloat() / FAILED_PHASE_ORDER.size).coerceIn(0.15f, 1f)

    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Timing", style = NetstatType.CardTitle)
            Text("stopped at ${phaseDisplay(failedPhase)}", style = NetstatType.BadgeLarge.copy(color = NetstatColors.Error))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFECECF2)),
        ) {
            Box(Modifier.fillMaxHeight().weight(reachedFraction).background(NetstatColors.BadgeDot))
            Box(Modifier.fillMaxHeight().weight((1f - reachedFraction).coerceAtLeast(0.001f)))
        }
        Spacer(Modifier.height(12.dp))
        if (reached.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.BadgeDot))
                Spacer(Modifier.width(9.dp))
                Text(
                    reached.joinToString(" · ") { phaseShortLabel(it) },
                    style = NetstatType.Body.copy(fontSize = 12.5.sp),
                )
                Spacer(Modifier.weight(1f))
                Text("reached", style = NetstatType.Value.copy(fontSize = 12.5.sp, color = NetstatColors.TextSecondary))
            }
            Spacer(Modifier.height(9.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.Error))
            Spacer(Modifier.width(9.dp))
            Text(phaseFullLabel(failedPhase), style = NetstatType.Body.copy(fontSize = 12.5.sp))
            Spacer(Modifier.weight(1f))
            Text("failed", style = NetstatType.Value.copy(fontSize = 12.5.sp, color = NetstatColors.Error))
        }
        if (notReached.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD6D5DD)))
                Spacer(Modifier.width(9.dp))
                Text(
                    notReached.joinToString(" · ") { phaseShortLabel(it) },
                    style = NetstatType.Body.copy(fontSize = 12.5.sp, color = NetstatColors.TextFaint),
                )
                Spacer(Modifier.weight(1f))
                Text("not reached", style = NetstatType.Value.copy(fontSize = 12.5.sp, color = NetstatColors.TextFaint))
            }
        }
    }
}

@Composable
private fun ErrorBannerCard(errorType: String?, errorMessage: String?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(Brush.verticalGradient(listOf(NetstatColors.ErrorBannerTop, NetstatColors.ErrorBannerBottom)))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(NetstatColors.Error),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Request failed", style = NetstatType.BannerTitle.copy(color = NetstatColors.ErrorTitle))
                Text(ErrorExplanations.summary(errorType), style = NetstatType.BannerSubtitle.copy(color = NetstatColors.OnErrorContainer))
            }
        }
        val detailText = errorMessage ?: errorType
        if (detailText != null) {
            Text(
                detailText,
                fontFamily = MonoFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = NetstatColors.OnErrorContainer,
                lineHeight = 19.5.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x99FFFFFF))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun WhatToCheckCard(errorType: String?) {
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        CardLabel("What to check")
        Spacer(Modifier.height(12.dp))
        TipRows(ErrorExplanations.tips(errorType))
    }
}

@Composable
private fun TipRows(tips: List<ErrorExplanations.Tip>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tips.forEach { tip ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    tipIconVector(tip.icon),
                    contentDescription = null,
                    tint = NetstatColors.TextMuted,
                    modifier = Modifier.padding(top = 1.dp).size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(tip.text, style = NetstatType.Body.copy(lineHeight = 19.5.sp))
            }
        }
    }
}

private fun tipIconVector(icon: ErrorExplanations.TipIcon): ImageVector = when (icon) {
    ErrorExplanations.TipIcon.WIFI -> Icons.Outlined.Wifi
    ErrorExplanations.TipIcon.GLOBE -> Icons.Outlined.Public
    ErrorExplanations.TipIcon.LOCK -> Icons.Outlined.Lock
    ErrorExplanations.TipIcon.CLOCK -> Icons.Outlined.Schedule
    ErrorExplanations.TipIcon.SERVER -> Icons.Outlined.Dns
}

/** Dashed-outline "+ Add tag" chip that opens the add-tag dialog. */
@Composable
private fun AddTagChip(onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(NetstatShapes.Chip)
            .drawBehind {
                drawRoundRect(
                    color = NetstatColors.Outline,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))),
                )
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Default.Add, contentDescription = null, tint = NetstatColors.Accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("Add tag", style = NetstatType.Chip.copy(color = NetstatColors.Accent))
    }
}

@Composable
private fun AddTagDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add tag") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Tag") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onAdd(text) }, enabled = text.isNotBlank()) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PillButton(text: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg = if (filled) NetstatColors.AccentContainer else Color.Transparent
    val fg = if (filled) NetstatColors.OnAccentContainer else NetstatColors.Accent
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(NetstatShapes.Screen)
            .background(bg)
            .then(
                if (filled) Modifier
                else Modifier.border(1.dp, NetstatColors.Outline, NetstatShapes.Screen)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}

private fun shortContentType(contentType: String): String {
    val ct = contentType.lowercase()
    return when {
        "json" in ct -> "JSON"
        "html" in ct -> "HTML"
        "xml" in ct -> "XML"
        "image" in ct -> "Image"
        "form" in ct -> "Form"
        "text" in ct -> "Text"
        else -> ct.substringAfter('/').substringBefore(';').take(12)
    }
}

/** Second-line preview for the Security drill: "TLS 1.3 · AES-128-GCM · host". */
private fun tlsSummary(tlsVersion: String, cipherSuite: String?, host: String?): String =
    listOfNotNull(
        formatTlsVersion(tlsVersion),
        cipherSuite?.let(::shortCipher),
        host?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

/** Condense a cipher suite name to its algorithm core, e.g. "TLS_AES_128_GCM_SHA256" → "AES-128-GCM". */
private fun shortCipher(cipher: String): String {
    var s = cipher.uppercase()
    s = if ("WITH_" in s) s.substringAfter("WITH_") else s.removePrefix("TLS_")
    val parts = s.split("_").filterNot { it.startsWith("SHA") }
    return parts.joinToString("-").ifEmpty { cipher }
}

// --- Previews ---

@Composable
private fun DetailPreview(detail: TransactionDetail) {
    NetstatTheme {
        DetailScaffold(
            detail = detail,
            onBack = {},
            onNavigateToBody = {},
            onNavigateToTls = {},
            onNavigateToCookies = {},
            onNavigateToQueryParams = {},
            onExport = {},
            onAddTag = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun TransactionDetailSuccessPreview() = DetailPreview(PreviewData.detail)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun TransactionDetailPostPreview() = DetailPreview(PreviewData.postDetail)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun TransactionDetailFailedPreview() = DetailPreview(PreviewData.failedDetail)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun TransactionDetail404Preview() = DetailPreview(PreviewData.notFoundDetail)
