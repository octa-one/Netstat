package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.ConnectionPhase
import aam.netstat.internal.data.db.GraphQlErrorCapture
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.CurlExporter
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.KeyBadge
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatConfirmDialog
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.TagChip
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatHttpProtocol
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.formatTlsVersion
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.tls.TlsStatus
import aam.netstat.internal.ui.detail.tls.tlsStatusFor
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.list.connectionName
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RobotoFamily
import aam.netstat.internal.ui.theme.RolePalette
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

@Composable
internal fun TransactionDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onNavigateToCookies: (Long) -> Unit = {},
    onNavigateToBody: (type: String) -> Unit = {},
    onNavigateToTls: () -> Unit = {},
    onNavigateToQueryParams: () -> Unit = {},
    /** Scopes the list to this stream's events (3L), the way a socket scopes it to its frames. */
    onViewStreamEvents: (Long, String) -> Unit = { _, _ -> },
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val sections by viewModel.sections.collectAsState()
    val dialog by viewModel.dialog.collectAsState()
    val copy = rememberCopyAction()
    val snackbar = LocalNetstatSnackbar.current

    DetailScaffold(
        detail = detail,
        sections = sections,
        dialog = dialog,
        onOpenDialog = viewModel::openDialog,
        onCloseDialog = viewModel::closeDialog,
        onBack = onBack,
        onNavigateToBody = onNavigateToBody,
        onNavigateToTls = onNavigateToTls,
        onNavigateToCookies = { onNavigateToCookies(transactionId) },
        onNavigateToQueryParams = onNavigateToQueryParams,
        onExport = { viewModel.openDialog(DetailDialog.Export) },
        // 2h: cURL is a first-class row, not something hidden behind the export sheet.
        onCopyCurl = {
            val curl = detail?.let { CurlExporter.exportSingle(it, viewModel::getBodyBytes) }
            if (curl != null) {
                copy(curl, "Copied as cURL")
            } else {
                snackbar.show("Nothing to copy", showCheck = false)
            }
        },
        onDelete = { viewModel.openDialog(DetailDialog.ConfirmDelete) },
        onAddTag = viewModel::addTag,
        onViewStreamEvents = { name -> onViewStreamEvents(transactionId, name) },
    )

    when (dialog) {
        DetailDialog.Export -> ExportSheet(
            transactionIds = listOf(transactionId),
            onDismiss = { viewModel.closeDialog() },
        )

        DetailDialog.ConfirmDelete -> NetstatConfirmDialog(
            title = "Delete this transaction?",
            message = "The request, the response and their stored bodies will be deleted from this " +
                "device. Everything else you captured is kept.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteTransaction()
                onBack()
            },
            onDismiss = { viewModel.closeDialog() },
        )

        // The remaining two belong to the body and are drawn there, beside what they explain.
        else -> Unit
    }
}

@Composable
private fun DetailScaffold(
    detail: TransactionDetail?,
    sections: TransactionSections,
    dialog: DetailDialog?,
    onOpenDialog: (DetailDialog) -> Unit,
    onCloseDialog: () -> Unit,
    onBack: () -> Unit,
    onNavigateToBody: (type: String) -> Unit,
    onNavigateToTls: () -> Unit,
    onNavigateToCookies: () -> Unit,
    onNavigateToQueryParams: () -> Unit,
    onExport: () -> Unit,
    onCopyCurl: () -> Unit = {},
    onDelete: () -> Unit = {},
    onAddTag: (String) -> Unit = {},
    onViewStreamEvents: (String) -> Unit = {},
) {
    val isFailed = detail?.transaction?.status == "failed"
    // 3f names the screen after the operation, because "Transaction" says nothing that the request
    // line below it does not, while "mutation SignIn" is what the user came looking for.
    val operationName = detail?.request?.gqlOperationName
    NetstatDetailScaffold(
        title = when {
            isFailed -> "Request"
            operationName != null -> listOfNotNull(detail.request?.gqlOperation, operationName).joinToString(" ")
            else -> "Transaction"
        },
        subtitle = detail?.request?.let { "${it.method} ${it.path}" },
        onBack = onBack,
        // 1dp divider directly under the app bar — success layout only (1d).
        showDivider = detail != null && !isFailed,
        loading = detail == null,
        // Every state carries the kebab (1d/1L/3b); export lives behind it.
        actions = {
            // 2h: copy as cURL · export (all five formats) · destructive delete.
            NetstatOverflowAction { dismiss ->
                NetstatMenuItem(
                    text = "Copy as cURL",
                    icon = Icons.Default.ContentCopy,
                    enabled = detail?.request != null,
                    onClick = { dismiss(); onCopyCurl() },
                )
                NetstatMenuItem(
                    text = "Export…",
                    icon = Icons.Default.Share,
                    onClick = { dismiss(); onExport() },
                )
                NetstatMenuDivider()
                NetstatMenuItem(
                    text = "Delete",
                    icon = Icons.Default.Delete,
                    destructive = true,
                    enabled = detail != null,
                    onClick = { dismiss(); onDelete() },
                )
            }
        },
    ) { innerPadding ->
        if (detail != null) {
            DetailBody(
                detail = detail,
                sections = sections,
                dialog = dialog,
                onOpenDialog = onOpenDialog,
                onCloseDialog = onCloseDialog,
                modifier = Modifier.padding(innerPadding),
                onNavigateToBody = onNavigateToBody,
                onNavigateToTls = onNavigateToTls,
                onNavigateToCookies = onNavigateToCookies,
                onNavigateToQueryParams = onNavigateToQueryParams,
                onAddTag = onAddTag,
                onViewStreamEvents = onViewStreamEvents,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailBody(
    detail: TransactionDetail,
    sections: TransactionSections,
    dialog: DetailDialog?,
    onOpenDialog: (DetailDialog) -> Unit,
    onCloseDialog: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToBody: (type: String) -> Unit,
    onNavigateToTls: () -> Unit,
    onNavigateToCookies: () -> Unit,
    onNavigateToQueryParams: () -> Unit,
    onAddTag: (String) -> Unit,
    onViewStreamEvents: (String) -> Unit = {},
) {
    val copy = rememberCopyAction()
    val request = detail.request
    val response = detail.response
    val status = detail.transaction.status
    val isFailed = status == "failed"
    val isInFlight = status == "in_progress"
    /** The process died mid-call. Whatever is on screen is all that was ever captured. */
    val isInterrupted = status == "interrupted"
    val isStream = detail.transaction.kind == TransactionKind.SSE

    // Decoded once, in the ViewModel — see TransactionSections.
    val gqlErrors = sections.gqlErrors
    val reqHeaderCount = sections.requestHeaders.size
    val respHeaderCount = sections.responseHeaders.size
    val queryParams = sections.queryParams
    val sentCookies = sections.sentCookies
    val setCookies = sections.setCookies

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isInterrupted) {
            // Above everything, because it changes how the rest of the screen should be read: a
            // missing header or a body that stops early is the capture ending, not the server.
            StateBanner(
                tone = BannerTone.Warning,
                title = "Interrupted",
                subtitle = "The app closed while this was still running — capture ends here.",
            )
        }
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
                    copy(msg, "Error copied")
                },
            )
        } else if (isInFlight || (isInterrupted && response == null)) {
            // 3b order: URL (no copy) → status/elapsed → in-flight timing → dimmed response slot
            request?.url?.let { url -> RequestUrlCard(url, showCopy = false) }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isInFlight) {
                    InFlightStatusCell(Modifier.weight(1f))
                    ElapsedCell(startedAt = detail.transaction.timestamp, modifier = Modifier.weight(1f))
                } else {
                    // No spinner and no clock: this one is not coming, and there is no elapsed to
                    // count — the response never arrived, so the call has no measured duration.
                    StatCell(
                        "Method",
                        request?.method ?: "-",
                        Modifier.weight(1f),
                        valueColor = methodColors(request?.method).content,
                    )
                    StatCell("Status", "—", Modifier.weight(1f), valueFontSize = 15.sp)
                }
            }

            InFlightTimingCard(detail.timing, interrupted = !isInFlight)
            if (isInFlight) PendingResponseCard()
        } else {
            // 1d order: URL → stat grid → request → response → timing → params → cookies → security → tags
            // 3f puts the operation ahead of all of it: for a GraphQL endpoint every transaction
            // has the same URL and method, and the operation is the only thing that identifies one.
            if (request?.gqlOperationName != null || request?.gqlOperation != null) {
                OperationCard(
                    name = request.gqlOperationName,
                    type = request.gqlOperation,
                    persisted = request.gqlPersisted,
                )
            }

            request?.url?.let { url -> RequestUrlCard(url, showCopy = true) }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val code = response?.statusCode
                    StatusStatCell(
                        code = code,
                        status = status,
                        modifier = Modifier.weight(1f),
                        onInfo = code?.let { { onOpenDialog(DetailDialog.StatusCode) } },
                        // 3f: a GraphQL 200 whose body carried errors is not a success, and the
                        // status cell is where that has to be said — the code alone is a lie here.
                        gqlErrorCount = response?.gqlErrorCount?.takeIf { it > 0 },
                    )
                    StatCell(
                        "Method",
                        request?.method ?: "-",
                        Modifier.weight(1f),
                        valueColor = methodColors(request?.method).content,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCell("Protocol", formatHttpProtocol(response?.httpProtocol), Modifier.weight(1f), valueFontSize = 15.sp)
                    val durationText = response?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it) } ?: "—"
                    StatCell("Duration", durationText, Modifier.weight(1f), valueFontSize = 15.sp)
                }
            }

            // 3f — the errors a 200 was carrying, before the request and response drills, because
            // they are the answer to "what went wrong" and the bodies are only the evidence.
            if (gqlErrors.isNotEmpty()) {
                GraphQlErrorsCard(
                    errors = gqlErrors,
                    onCopy = {
                        copy(
                            gqlErrors.joinToString("\n") { error ->
                                listOfNotNull(error.message, error.code, error.path?.let { "path: $it" })
                                    .joinToString(" · ")
                            },
                            "GraphQL errors copied",
                        )
                    },
                )
            }

            // Request card
            NetstatDrillRow(
                icon = Icons.Default.ArrowUpward,
                iconTint = NetstatColors.RequestBlue,
                iconBg = NetstatColors.RequestBlueContainer,
                title = "Request",
                // A GraphQL request's content type is `application/json` on every single one of
                // them; naming the protocol says more (3f).
                badgeText = if (request?.gqlOperation != null || request?.gqlOperationName != null) {
                    "GraphQL"
                } else {
                    request?.contentType?.let(::shortContentType)
                },
                badgeContent = if (request?.gqlOperationName != null || request?.gqlOperation != null) {
                    RolePalette.Purple.content
                } else {
                    NetstatColors.RequestBlue
                },
                badgeContainer = if (request?.gqlOperationName != null || request?.gqlOperation != null) {
                    RolePalette.Purple.container
                } else {
                    NetstatColors.RequestBlueContainer
                },
                badgeMono = request?.gqlOperationName == null && request?.gqlOperation == null,
                meta = listOfNotNull(
                    request?.gqlVariableCount?.takeIf { it > 0 }?.let { "$it vars" }
                        ?: "$reqHeaderCount hdrs",
                    request?.size?.takeIf { it > 0 }?.let { formatSize(it) },
                ).joinToString(" · "),
                subtitle = request?.bodyPreview,
                onClick = { onNavigateToBody("request") },
            )

            // Response card
            if (response != null) {
                val carriesErrors = (response.gqlErrorCount ?: 0) > 0
                NetstatDrillRow(
                    icon = Icons.Default.ArrowDownward,
                    iconTint = if (carriesErrors) RolePalette.Warn.content else NetstatColors.SecureGreen,
                    iconBg = if (carriesErrors) RolePalette.Warn.container else NetstatColors.SecureContainer,
                    title = "Response",
                    // "data + errors" is what a partial GraphQL result actually is, and it warns
                    // that the body is not the clean shape the 200 implies.
                    badgeText = if (carriesErrors) {
                        "data + errors"
                    } else {
                        response.contentType?.let(::shortContentType)
                    },
                    badgeContent = if (carriesErrors) RolePalette.Warn.content else NetstatColors.SecureGreen,
                    badgeContainer = if (carriesErrors) RolePalette.Warn.container else NetstatColors.SecureContainer,
                    badgeMono = !carriesErrors,
                    meta = "$respHeaderCount hdrs" + (response.size.takeIf { it > 0 }?.let { " · ${formatSize(it)}" } ?: ""),
                    subtitle = response.bodyPreview,
                    onClick = { onNavigateToBody("response") },
                )
            }

            // 3j → 3L: a stream's events live in the list, scoped to it, exactly as a socket's
            // frames do — there is one feed, not a second list per connection.
            if (isStream) {
                val open = detail.transaction.closedAt == null && status != "failed"
                val events = detail.transaction.eventCount ?: 0
                NetstatDrillRow(
                    icon = Icons.Default.RssFeed,
                    iconTint = RolePalette.Amber.content,
                    iconBg = RolePalette.Amber.container,
                    title = "Stream events",
                    badgeText = if (open) "LIVE" else "ENDED",
                    badgeContent = if (open) RolePalette.Green.content else RolePalette.Neutral.content,
                    badgeContainer = if (open) RolePalette.Green.container else RolePalette.Neutral.container,
                    badgeMono = false,
                    meta = if (events == 1) "1 event" else "$events events",
                    subtitle = "Filters the list to this stream",
                    subtitleMono = false,
                    onClick = { onViewStreamEvents(connectionName(request?.path, request?.host)) },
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

            // Query params
            if (queryParams.isNotEmpty()) {
                NetstatDrillRow(
                    icon = Icons.Outlined.Search,
                    iconTint = CodeSyntax.Attr,
                    iconBg = ParamsIconBg,
                    title = "Query parameters",
                    meta = "${queryParams.size} params",
                    subtitle = queryParamsPreview(queryParams),
                    onClick = onNavigateToQueryParams,
                )
            }

            // Cookies
            if (sentCookies.isNotEmpty() || setCookies.isNotEmpty()) {
                NetstatDrillRow(
                    icon = Icons.Default.Cookie,
                    iconTint = RolePalette.Amber.content,
                    iconBg = RolePalette.Amber.container,
                    title = "Cookies",
                    meta = cookieMeta(sentCookies.size, setCookies.size),
                    subtitle = cookiePreview(sentCookies.map { it.first }, setCookies.map { it.name }),
                    onClick = onNavigateToCookies,
                )
            }

            // Security card — the badge carries the same verdict the TLS screen computes (2y/2z/3a),
            // so an expired, expiring or weak connection is never advertised as green "Valid" here.
            response?.tlsVersion?.let { tls ->
                val verdict = remember(response) { tlsStatusFor(response) }
                val badgeLabel = when (verdict) {
                    TlsStatus.Secure -> "Valid"
                    TlsStatus.Expiring -> "Expires soon"
                    TlsStatus.Weak -> "Weak"
                    TlsStatus.Expired -> "Expired"
                }
                val badgeTone = when (verdict) {
                    TlsStatus.Secure -> NetstatColors.SecureGreen to NetstatColors.SecureContainer
                    TlsStatus.Expiring, TlsStatus.Weak -> RolePalette.Warn.content to RolePalette.Warn.container
                    TlsStatus.Expired -> NetstatColors.Error to NetstatColors.ErrorContainer
                }
                NetstatDrillRow(
                    icon = if (verdict == TlsStatus.Secure) Icons.Default.VerifiedUser else Icons.Default.Warning,
                    iconTint = badgeTone.first,
                    iconBg = badgeTone.second,
                    title = "Security",
                    badgeText = badgeLabel,
                    badgeContent = badgeTone.first,
                    badgeContainer = badgeTone.second,
                    badgeMono = false,
                    subtitle = tlsSummary(tls, response.cipherSuite, request?.host),
                    onClick = onNavigateToTls,
                )
            }

            // Tags (always shown so the "+ Add tag" affordance is present)
            NetstatCard(modifier = Modifier.fillMaxWidth()) {
                CardLabel("Tags")
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    detail.tags.forEach { TagChip(it) }
                    AddTagChip(onClick = { onOpenDialog(DetailDialog.AddTag) })
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (dialog == DetailDialog.AddTag) {
        AddTagDialog(
            onAdd = { onAddTag(it); onCloseDialog() },
            onDismiss = onCloseDialog,
        )
    }

    // 1s — opened from the info icon on the Status cell.
    if (dialog == DetailDialog.StatusCode && response != null) {
        StatusCodeSheet(
            statusCode = response.statusCode,
            status = status,
            responseHeaders = response.headers,
            onDismiss = onCloseDialog,
        )
    }
}

@Composable
private fun RequestUrlCard(url: String, showCopy: Boolean) {
    val copy = rememberCopyAction()
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row {
            Column(Modifier.weight(1f)) {
                CardLabel("Request URL")
                Spacer(Modifier.height(6.dp))
                Text(url, style = NetstatType.Value.copy(lineHeight = 20.sp))
            }
            if (showCopy) {
                CopyIconButton(
                    contentDescription = "Copy URL",
                    onClick = { copy(url, "URL copied") },
                    modifier = Modifier.padding(start = 2.dp),
                    tint = NetstatColors.TextSecondary,
                    iconSize = 20.dp,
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

/** Icon-tile background of the query-parameters drill (1d) — the purple pair of [CodeSyntax.Attr]. */
private val ParamsIconBg = Color(0xFFEDE6F6)

/** The lighter stripe of the in-progress timing segment (3b); the darker one is [NetstatColors.Outline]. */
private val StripeLight = Color(0xFFD9DAE1)

/**
 * The Status cell of 1d: the code in its status color with the reason phrase set beside it as
 * wrapping Roboto, plus the info affordance that opens the 1s explanation sheet.
 * (A local variant of [StatCell] — that one clamps its value row to a single line.)
 */
@Composable
private fun StatusStatCell(
    code: Int?,
    status: String,
    modifier: Modifier = Modifier,
    onInfo: (() -> Unit)? = null,
    /**
     * Errors the response body carried despite the code. GraphQL answers a failed operation with
     * 200 and puts the failure in `errors`, so the cell would otherwise read as a clean success
     * on exactly the transactions the user is looking for (3f).
     */
    gqlErrorCount: Int? = null,
) {
    val carriesErrors = (gqlErrorCount ?: 0) > 0
    val role = if (carriesErrors) RolePalette.Warn else statusColors(code, status)
    val phrase = buildString {
        code?.let { append(HttpCodeExplanations.reasonPhrase(it)) }
        if (carriesErrors) {
            if (isNotEmpty()) append(" · ")
            append(if (gqlErrorCount == 1) "1 error in body" else "$gqlErrorCount errors in body")
        }
    }
    // One Text: the mono code and the Roboto phrase share a baseline and the phrase wraps under it.
    val value = buildAnnotatedString {
        withStyle(
            SpanStyle(
                fontFamily = MonoFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = role.content,
            ),
        ) {
            append(code?.toString() ?: "···")
        }
        if (phrase.isNotEmpty()) {
            append("  ")
            withStyle(
                SpanStyle(
                    fontFamily = RobotoFamily,
                    fontSize = 12.5.sp,
                    color = NetstatColors.TextTertiary,
                ),
            ) {
                append(phrase)
            }
        }
    }
    val base = modifier.clip(NetstatShapes.Card).background(NetstatColors.Card)
    Column(
        modifier = (if (onInfo != null) base.clickable(onClick = onInfo) else base)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("STATUS", style = NetstatType.SectionLabel)
            Spacer(Modifier.weight(1f))
            if (onInfo != null) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = "What this status code means",
                    tint = NetstatColors.TextFaint,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(value, lineHeight = 20.sp)
    }
}

/**
 * Design 3f's operation card: the purple GraphQL glyph, the operation's name and its type.
 *
 * It leads the screen because a GraphQL endpoint answers everything on one URL with one method —
 * the operation is the only field that tells two transactions apart.
 */
@Composable
private fun OperationCard(name: String?, type: String?, persisted: Boolean) {
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(RolePalette.Purple.container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Hub,
                    contentDescription = null,
                    tint = RolePalette.Purple.content,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                CardLabel("Operation")
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        // An anonymous operation is legal GraphQL; saying so beats a blank line.
                        text = name ?: "anonymous",
                        style = NetstatType.StatValue.copy(fontSize = 15.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    type?.let { KeyBadge(it, tone = RolePalette.Purple) }
                    if (persisted) KeyBadge("persisted", tone = RolePalette.Neutral)
                }
            }
        }
    }
}

/**
 * Design 3f's errors card: one row per entry of the response's `errors` array — the message set as
 * prose, and its code, path and source location as chips beneath.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GraphQlErrorsCard(errors: List<GraphQlErrorCapture>, onCopy: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card),
    ) {
        CardSectionHeader(
            title = "GraphQL errors",
            badge = { KeyBadge(errors.size.toString(), tone = RolePalette.Warn, mono = true) },
            trailing = { CopyIconButton(contentDescription = "Copy GraphQL errors", onClick = onCopy) },
        )
        errors.forEach { error ->
            CardRowDivider()
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    error.message,
                    style = NetstatType.Body.copy(fontSize = 13.sp, lineHeight = 19.sp),
                )
                val chips = listOfNotNull(
                    error.code?.let { it to RolePalette.Warn },
                    error.path?.let { "path: $it" to RolePalette.Muted },
                    error.location?.let { it to RolePalette.Muted },
                )
                if (chips.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        chips.forEach { (text, tone) -> KeyBadge(text, tone = tone, mono = true) }
                    }
                }
            }
        }
    }
}

/** 3b Status cell: spinner ring + "In flight" instead of a code. */
@Composable
private fun InFlightStatusCell(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text("STATUS", style = NetstatType.SectionLabel)
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = NetstatColors.Accent,
                trackColor = NetstatColors.Outline,
                strokeWidth = 2.5.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "In flight",
                style = NetstatType.CardTitle.copy(color = NetstatColors.TextTertiary),
            )
        }
    }
}

/** 3b Elapsed cell — ticks off the captured start timestamp; nothing is persisted for it. */
@Composable
private fun ElapsedCell(startedAt: Long, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(100)
        }
    }
    StatCell(
        label = "Elapsed",
        value = formatDuration((now - startedAt).coerceAtLeast(0L)),
        modifier = modifier,
    )
}

/**
 * 3b timing card: the phases that already completed, then a striped segment for the one still
 * running. Phase rows only appear once a real measurement exists — while the adapter has not
 * persisted any timing yet the card is just the striped bar and the "in progress" legend row.
 *
 * [interrupted] says the call is not running any more: the phases that did complete are still
 * measurements, but the striped tail is where the capture ended rather than something to wait for.
 * The stripes stay — they mean "unmeasured" either way — and only the words change, because a card
 * that says "waiting…" about a call from a process that is gone is the ticking-clock bug in
 * another shape.
 */
@Composable
private fun InFlightTimingCard(timing: TransactionTimingEntity?, interrupted: Boolean = false) {
    val done = timing?.let { timingPhases(it) }.orEmpty()
    val doneMs = done.sumOf { it.ms }.coerceAtLeast(1L)
    val stripeWidth = with(LocalDensity.current) { 12.dp.toPx() }
    val stripes = Brush.linearGradient(
        colorStops = arrayOf(
            0f to NetstatColors.Outline,
            0.5f to NetstatColors.Outline,
            0.5f to StripeLight,
            1f to StripeLight,
        ),
        start = Offset.Zero,
        end = Offset(stripeWidth, 0f),
        tileMode = TileMode.Repeated,
    )

    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Timing breakdown", style = NetstatType.CardTitle)
            Text(
                if (interrupted) "incomplete" else "waiting…",
                style = NetstatType.Meta.copy(fontSize = 11.5.sp),
            )
        }
        Spacer(Modifier.height(13.dp))
        Row(
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(NetstatColors.DividerStrong),
        ) {
            done.forEach { p ->
                Box(Modifier.fillMaxHeight().weight(p.ms.coerceAtLeast(1L).toFloat()).background(p.color))
            }
            // The running phase has no measurement yet — give it half the bar next to what's done.
            Box(Modifier.fillMaxHeight().weight(doneMs.toFloat()).background(stripes))
        }
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            done.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(p.color))
                    Spacer(Modifier.width(9.dp))
                    Text(p.label, style = NetstatType.Body.copy(fontSize = 12.5.sp))
                    Spacer(Modifier.weight(1f))
                    Text("${p.ms} ms", style = NetstatType.Value.copy(fontSize = 12.sp, color = NetstatColors.TextSecondary))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(NetstatColors.Outline))
                Spacer(Modifier.width(9.dp))
                Text(inFlightPhaseLabel(done), style = NetstatType.Body.copy(fontSize = 12.5.sp))
                Spacer(Modifier.weight(1f))
                Text(
                    if (interrupted) "never measured" else "in progress",
                    style = NetstatType.Value.copy(fontSize = 12.sp, color = NetstatColors.TextMuted),
                )
            }
        }
    }
}

/** The phase the call is sitting in: the first one after everything already measured. */
private fun inFlightPhaseLabel(done: List<TimingPhase>): String =
    phaseFullLabel(
        when (done.size) {
            0 -> ConnectionPhase.DNS
            1 -> ConnectionPhase.TCP
            2 -> ConnectionPhase.TLS
            3 -> ConnectionPhase.TTFB
            else -> ConnectionPhase.TRANSFER
        },
    )

/** 3b's dimmed placeholder where the Response drill will appear. */
@Composable
private fun PendingResponseCard() {
    NetstatCard(
        modifier = Modifier.fillMaxWidth().alpha(0.55f),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(NetstatColors.DividerStrong),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.ArrowDownward,
                    contentDescription = null,
                    tint = NetstatColors.TextFaint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Response", style = NetstatType.CardTitle.copy(color = NetstatColors.TextTertiary))
                Spacer(Modifier.height(3.dp))
                Text(
                    "not received yet",
                    style = NetstatType.Meta.copy(fontSize = 11.5.sp, color = NetstatColors.TextFaint),
                )
            }
        }
    }
}

/** Drill preview for the query-parameters card: "page=1 · limit=20 · q · tag ×2". */
private fun queryParamsPreview(params: List<QueryParam>): String? {
    if (params.isEmpty()) return null
    return params
        .distinctBy { it.name }
        .joinToString(" · ") { param ->
            when {
                param.occurrences > 1 -> "${param.name} ×${param.occurrences}"
                param.value.isNotEmpty() && param.value.length <= 8 && ' ' !in param.value -> "${param.name}=${param.value}"
                else -> param.name
            }
        }
}

/** Drill meta for the cookies card: "2 sent · 1 set". */
private fun cookieMeta(sent: Int, set: Int): String =
    listOfNotNull(
        sent.takeIf { it > 0 }?.let { "$it sent" },
        set.takeIf { it > 0 }?.let { "$it set" },
    ).joinToString(" · ")

/** Drill preview for the cookies card: "sid · locale — Set-Cookie: sid". */
private fun cookiePreview(sentNames: List<String>, setNames: List<String>): String? {
    val sent = sentNames.joinToString(" · ")
    val set = setNames.joinToString(", ")
    return when {
        sent.isNotEmpty() && set.isNotEmpty() -> "$sent — Set-Cookie: $set"
        sent.isNotEmpty() -> sent
        set.isNotEmpty() -> "Set-Cookie: $set"
        else -> null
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
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(TimingColors.Track),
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
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(TimingColors.Inactive))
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
    // The dialog itself now survives a rotation, so the half-typed tag in it has to as well.
    var text by rememberSaveable { mutableStateOf("") }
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
            sections = sectionsOf(detail),
            dialog = null,
            onOpenDialog = {},
            onCloseDialog = {},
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

/** Sample data for the states `PreviewData` doesn't carry (in-flight, long reason phrase). */
private object DetailPreviewSamples {
    val inFlight = TransactionDetail(
        transaction = PreviewData.transaction.copy(
            id = 7L,
            status = "in_progress",
            timestamp = System.currentTimeMillis() - 2_400L,
        ),
        request = PreviewData.request.copy(
            url = "https://api.example.com/api/v2/notifications",
            path = "/api/v2/notifications",
        ),
        response = null,
        tags = emptyList(),
        timing = TransactionTimingEntity(transactionId = 7L, dnsMs = 12, tcpMs = 8, tlsMs = 24),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun TransactionDetailInFlightPreview() = DetailPreview(DetailPreviewSamples.inFlight)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatusStatCellPreview() {
    NetstatTheme {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusStatCell(code = 200, status = "success", modifier = Modifier.weight(1f), onInfo = {})
            StatusStatCell(code = 407, status = "success", modifier = Modifier.weight(1f), onInfo = {})
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun InFlightCellsPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InFlightStatusCell(Modifier.weight(1f))
                ElapsedCell(startedAt = System.currentTimeMillis() - 2_400L, modifier = Modifier.weight(1f))
            }
            InFlightTimingCard(TransactionTimingEntity(transactionId = 7L, dnsMs = 12, tcpMs = 8, tlsMs = 24))
            PendingResponseCard()
        }
    }
}

/** The same phases, on a call whose process died in TTFB — same bar, nothing still coming. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun InterruptedTimingPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StateBanner(
                tone = BannerTone.Warning,
                title = "Interrupted",
                subtitle = "The app closed while this was still running — capture ends here.",
            )
            InFlightTimingCard(
                TransactionTimingEntity(transactionId = 7L, dnsMs = 12, tcpMs = 8, tlsMs = 24),
                interrupted = true,
            )
        }
    }
}
