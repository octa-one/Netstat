package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.GraphQlErrorCapture
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.MOCK_TAG
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.BINARY_PREVIEW
import aam.netstat.internal.ui.common.CardActionPadding
import aam.netstat.internal.ui.common.CardInset
import aam.netstat.internal.ui.common.CopyIconInset
import aam.netstat.internal.ui.common.IconTile
import aam.netstat.internal.ui.common.IconTileSize
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StatRow
import aam.netstat.internal.ui.common.bodyPreviewLine
import aam.netstat.internal.ui.common.bodySizeLabel
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.CardRowPadding
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatConfirmDialog
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatDrillRow
import aam.netstat.internal.ui.common.NetstatFieldGroupCard
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.NetstatSectionCard
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.TagChip
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatHttpProtocol
import aam.netstat.internal.ui.common.formatTlsVersion
import aam.netstat.internal.ui.common.netstatCardSurface
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.detail.tls.TlsStatus
import aam.netstat.internal.ui.detail.tls.tlsStatusFor
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RobotoFamily
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TheaterComedy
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
    onMock: () -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState()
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
            viewModel.curl { curl ->
                if (curl != null) copy(curl) else snackbar.show("Nothing to copy", showCheck = false)
            }
        },
        onMock = onMock.takeIf { viewModel.mockingEnabled },
        onDelete = { viewModel.openDialog(DetailDialog.ConfirmDelete) },
        onAddTag = viewModel::addTag,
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
    /** Null when the host app did not allow mocking. */
    onMock: (() -> Unit)? = null,
    onDelete: () -> Unit = {},
    onAddTag: (String) -> Unit = {},
) {
    val isFailed = detail?.transaction?.status == "failed"
    // 3f names the screen after the operation, because "Transaction" says nothing that the request
    // line below it does not, while "mutation SignIn" is what the user came looking for.
    val operationName = detail?.request?.gqlOperationName
    NetstatDetailScaffold(
        title = when {
            isFailed -> "Request"
            operationName != null -> listOfNotNull(detail.request.gqlOperation, operationName).joinToString(" ")
            else -> "Transaction"
        },
        subtitle = detail?.request?.let { "${it.method} ${it.path}" },
        onBack = onBack,
        loading = detail == null || !sections.loaded,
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
                if (onMock != null) {
                    NetstatMenuItem(
                        text = "Mock this response",
                        icon = Icons.Default.TheaterComedy,
                        enabled = detail?.request != null,
                        onClick = { dismiss(); onMock() },
                    )
                }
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
) {
    val copy = rememberCopyAction()
    val request = detail.request
    val response = detail.response
    val status = detail.transaction.status
    val isFailed = status == "failed"
    val isInFlight = status == "in_progress"
    /** The process died mid-call. Whatever is on screen is all that was ever captured. */
    val isInterrupted = status == "interrupted"

    // Decoded once, in the ViewModel — see TransactionSections.
    val gqlErrors = sections.gqlErrors
    val reqHeaderCount = sections.requestHeaders.size
    val respHeaderCount = sections.responseHeaders.size
    val queryParams = sections.queryParams
    val sentCookies = sections.sentCookies
    val setCookies = sections.setCookies

    NetstatCardColumn(modifier = modifier) {
        if (MOCK_TAG in detail.tags) {
            StateBanner(
                tone = BannerTone.Warning,
                title = "Mocked",
                subtitle = "A rule on this device answered, failed or delayed this call.",
                icon = Icons.Default.TheaterComedy,
            )
        }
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
            // 1L order: error banner → what-to-check → URL → stat grid → timing
            ErrorBannerCard(
                errorType = detail.transaction.errorType,
                errorMessage = detail.transaction.errorMessage,
                onCopy = copy::invoke,
            )
            WhatToCheckCard(detail.transaction.errorType)
            request?.url?.let { url -> RequestUrlCard(url, showCopy = false) }

            // Real measured duration of the failed call (the error interceptor records durationMs
            // on the empty response); fall back to summed reached phases only if that's missing.
            val failedAfter = response?.durationMs?.takeIf { it > 0 }
                ?: detail.timing?.measuredMs()?.takeIf { it > 0 }
            StatRow { cell ->
                StatCell(
                    "Method",
                    request?.method ?: "-",
                    cell,
                    valueColor = methodColors(request?.method).content,
                )
                StatCell(
                    "Failed after",
                    failedAfter?.let { formatDuration(it) } ?: "—",
                    cell,
                    valueFontSize = 15.sp,
                )
            }

            // What was sent is half of debugging a failure, and it was captured before the call
            // failed — the headers and body are there even though no response is.
            RequestDrillRow(request, reqHeaderCount, onClick = { onNavigateToBody("request") })

            detail.timing?.let { t ->
                t.failedPhase?.let { phase -> FailedTimingCard(t, phase) }
            }
        } else if (isInFlight || (isInterrupted && response == null)) {
            // 3b order: URL (no copy) → status/elapsed → in-flight timing → dimmed response slot
            request?.url?.let { url -> RequestUrlCard(url, showCopy = false) }

            StatRow { cell ->
                if (isInFlight) {
                    InFlightStatusCell(cell)
                    ElapsedCell(startedAt = detail.transaction.timestamp, modifier = cell)
                } else {
                    // No spinner and no clock: this one is not coming, and there is no elapsed to
                    // count — the response never arrived, so the call has no measured duration.
                    StatCell(
                        "Method",
                        request?.method ?: "-",
                        cell,
                        valueColor = methodColors(request?.method).content,
                    )
                    StatCell("Status", "—", cell, valueFontSize = 15.sp)
                }
            }

            RequestDrillRow(request, reqHeaderCount, onClick = { onNavigateToBody("request") })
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
                StatRow { cell ->
                    val code = response?.statusCode
                    StatusStatCell(
                        code = code,
                        status = status,
                        modifier = cell,
                        onInfo = code?.let { { onOpenDialog(DetailDialog.StatusCode) } },
                        // 3f: a GraphQL 200 whose body carried errors is not a success, and the
                        // status cell is where that has to be said — the code alone is a lie here.
                        gqlErrorCount = response?.gqlErrorCount?.takeIf { it > 0 },
                    )
                    StatCell(
                        "Method",
                        request?.method ?: "-",
                        cell,
                        valueColor = methodColors(request?.method).content,
                    )
                }
                StatRow { cell ->
                    StatCell("Protocol", formatHttpProtocol(response?.httpProtocol), cell, valueFontSize = 15.sp)
                    val durationText = response?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it) } ?: "—"
                    StatCell("Duration", durationText, cell, valueFontSize = 15.sp)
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
                        )
                    },
                )
            }

            RequestDrillRow(request, reqHeaderCount, onClick = { onNavigateToBody("request") })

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
                        // Null when the body was too large to look: then only the errors are known.
                        if (response.gqlHasData == true) "data + errors" else "errors"
                    } else {
                        response.contentType?.let(::shortContentType)
                    },
                    badgeContent = if (carriesErrors) RolePalette.Warn.content else NetstatColors.SecureGreen,
                    badgeContainer = if (carriesErrors) RolePalette.Warn.container else NetstatColors.SecureContainer,
                    meta = "$respHeaderCount hdrs" + (response.bodySizeLabel()?.let { " · $it" } ?: ""),
                    subtitle = bodyPreviewLine(response.bodyPreview),
                    subtitleMono = bodyPreviewLine(response.bodyPreview) != BINARY_PREVIEW,
                    onClick = { onNavigateToBody("response") },
                )
            }

            // Timing breakdown (only phases with real measurements)
            detail.timing?.let { t ->
                TimingBreakdownCard(t, totalMs = response?.durationMs?.takeIf { it > 0 })
            }

            // Query params
            if (queryParams.isNotEmpty()) {
                NetstatDrillRow(
                    icon = Icons.Outlined.Search,
                    iconTint = CodeSyntax.Attr,
                    iconBg = NetstatColors.GraphQlContainer,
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
            response?.let { SecurityDrillRow(it, request?.host, onNavigateToTls) }

            TagsCard(detail.tags, onAddTag = { onOpenDialog(DetailDialog.AddTag) })
        }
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
                    onClick = { copy(url) },
                    modifier = Modifier.offset(x = CopyIconInset),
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
        style = NetstatType.SectionLabel,
    )
}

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
    val base = modifier.netstatCardSurface()
    Column(
        modifier = (if (onInfo != null) base.clickable(onClick = onInfo) else base)
            .padding(CardActionPadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("STATUS", style = NetstatType.SectionLabel)
            Spacer(Modifier.weight(1f))
            if (onInfo != null) {
                // Taller than the label, so it takes no height: the label stays level with its neighbour's.
                Box(Modifier.width(15.dp).height(1.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = "What this status code means",
                        tint = NetstatColors.TextFaint,
                        modifier = Modifier.requiredSize(15.dp),
                    )
                }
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
            IconTile(Icons.Default.Hub, tint = RolePalette.Purple.content, background = RolePalette.Purple.container)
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
                    type?.let { Pill(it, RolePalette.Purple) }
                    if (persisted) Pill("persisted", RolePalette.Neutral)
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
    NetstatSectionCard(
        title = "GraphQL errors",
        badge = { Pill(errors.size.toString(), RolePalette.Warn) },
        action = { CopyIconButton(contentDescription = "Copy GraphQL errors", onClick = onCopy) },
    ) {
        errors.forEach { error ->
            row {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(CardRowPadding),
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
                            chips.forEach { (text, tone) -> Pill(text, tone) }
                        }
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
            .netstatCardSurface()
            .padding(CardActionPadding),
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

/** 3b's dimmed placeholder where the Response drill will appear. */
@Composable
private fun PendingResponseCard() {
    NetstatCard(
        modifier = Modifier.fillMaxWidth().alpha(0.55f),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.ArrowDownward, tint = NetstatColors.TextFaint, background = NetstatColors.DividerStrong)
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

/**
 * The drill into the request's headers and body (1d). Every state of the screen has one: a
 * failed or unfinished call has no response to show, but what it sent was captured all the same.
 */
@Composable
private fun RequestDrillRow(request: HttpRequestEntity?, reqHeaderCount: Int, onClick: () -> Unit) {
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
        meta = listOfNotNull(
            request?.gqlVariableCount?.takeIf { it > 0 }?.let { "$it vars" }
                ?: "$reqHeaderCount hdrs",
            request?.bodySizeLabel(),
        ).joinToString(" · "),
        subtitle = bodyPreviewLine(request?.bodyPreview),
        subtitleMono = bodyPreviewLine(request?.bodyPreview) != BINARY_PREVIEW,
        onClick = onClick,
    )
}

@Composable
private fun ErrorBannerCard(errorType: String?, errorMessage: String?, onCopy: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .netstatCardSurface(Brush.verticalGradient(listOf(NetstatColors.ErrorBannerTop, NetstatColors.ErrorBannerBottom)))
            .padding(CardInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.Warning, tint = NetstatColors.OnErrorFill, background = NetstatColors.ErrorFill, size = IconTileSize.Hero)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Request failed", style = NetstatType.BannerTitle.copy(color = NetstatColors.ErrorTitle))
                Text(ErrorExplanations.summary(errorType), style = NetstatType.BannerSubtitle.copy(color = NetstatColors.OnErrorContainer))
            }
            val error = listOfNotNull(errorType, errorMessage).joinToString(": ")
            if (error.isNotEmpty()) {
                CopyIconButton(
                    contentDescription = "Copy error",
                    onClick = { onCopy(error) },
                    modifier = Modifier.offset(x = CopyIconInset),
                    tint = NetstatColors.OnErrorContainer,
                )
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
                    .background(NetstatColors.InsetVeil)
                    .padding(horizontal = 13.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun WhatToCheckCard(errorType: String?) {
    NetstatFieldGroupCard("What to check") {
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

/**
 * The tags on one row, always shown so the "+ Add tag" affordance is there. Shared by the HTTP and
 * the WebSocket screen: a tag is a property of a capture row, whichever protocol made it.
 */
@Composable
internal fun TagsCard(tags: List<String>, onAddTag: () -> Unit, modifier: Modifier = Modifier) {
    NetstatCard(modifier = modifier.fillMaxWidth()) {
        CardLabel("Tags")
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { TagChip(it) }
            AddTagChip(onClick = onAddTag)
        }
    }
}

/** Dashed-outline "+ Add tag" chip that opens the add-tag dialog. */
@Composable
private fun AddTagChip(onClick: () -> Unit) {
    val outline = NetstatColors.Outline
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(NetstatShapes.Chip)
            .drawBehind {
                drawRoundRect(
                    color = outline,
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
internal fun AddTagDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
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

/**
 * The Security drill row (2y/2z/3a): the TLS verdict as a badge, version, cipher and host below.
 * Nothing when the exchange was not over TLS. Shared with the WebSocket screen, whose handshake
 * is stored as a response like any other.
 */
@Composable
internal fun SecurityDrillRow(response: HttpResponseEntity, host: String?, onClick: () -> Unit) {
    val tls = response.tlsVersion ?: return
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
        subtitle = tlsSummary(tls, response.cipherSuite, host),
        onClick = onClick,
    )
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
        StatRow(Modifier.padding(12.dp)) { cell ->
            StatusStatCell(code = 200, status = "success", modifier = cell, onInfo = {})
            StatusStatCell(code = 407, status = "success", modifier = cell, onInfo = {})
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun InFlightCellsPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StatRow { cell ->
                InFlightStatusCell(cell)
                ElapsedCell(startedAt = System.currentTimeMillis() - 2_400L, modifier = cell)
            }
            InFlightTimingCard(TransactionTimingEntity(transactionId = 7L, dnsMs = 12, tcpMs = 8, tlsMs = 24))
            PendingResponseCard()
        }
    }
}
