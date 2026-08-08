package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

private val ContentTypePillBg = androidx.compose.ui.graphics.Color(0xFFDDE9FF)
private val ContentTypePillContent = androidx.compose.ui.graphics.Color(0xFF1652C9)
private val RedactedFg = androidx.compose.ui.graphics.Color(0xFF8A6100)
private val RedactedBg = androidx.compose.ui.graphics.Color(0xFFFBE7C0)
private const val MASKED_DOTS = "••••••••••••"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BodyDetailScreen(
    transactionId: Long,
    type: String,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val currentDetail = detail ?: return
    val isRequest = type == "request"
    val request = currentDetail.request
    val response = currentDetail.response
    val bodyRef = if (isRequest) request?.bodyRef else response?.bodyRef
    val contentType = if (isRequest) request?.contentType else response?.contentType
    val bodySize = if (isRequest) request?.size ?: 0L else response?.size ?: 0L
    val headersJson = if (isRequest) request?.headers else response?.headers
    val headers = remember(headersJson) { HeaderParser.parse(headersJson) }

    val clipboard = LocalClipboardManager.current

    var headersExpanded by remember { mutableStateOf(true) }
    val isJson = remember(contentType) { contentType?.contains("json", ignoreCase = true) == true }
    var viewMode by remember { mutableStateOf(if (isJson) BodyViewMode.JSON else BodyViewMode.RAW) }
    var wrapLines by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchCount by remember { mutableIntStateOf(0) }
    var currentMatchIndex by remember { mutableIntStateOf(0) }
    var searchFocused by remember { mutableStateOf(false) }
    var selectedPath by remember { mutableStateOf("$") }
    var overflowOpen by remember { mutableStateOf(false) }

    val requestLine = request?.let { "${it.method} ${it.path}" } ?: ""

    Scaffold(
        containerColor = NetstatColors.Screen,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (isRequest) "Request" else "Response",
                            style = NetstatType.ScreenTitle,
                        )
                        if (requestLine.isNotBlank()) {
                            Text(requestLine, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = NetstatColors.TextSecondary)
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Copy body") },
                                enabled = bodyRef != null,
                                onClick = {
                                    overflowOpen = false
                                    bodyRef?.let { ref ->
                                        viewModel.getBodyBytes(ref)?.let { bytes ->
                                            clipboard.setText(AnnotatedString(String(bytes, Charsets.UTF_8)))
                                        }
                                    }
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!isRequest && response != null) {
                    StatusStripCard(response = response, status = currentDetail.transaction.status)
                }
                if (headers.isNotEmpty()) {
                    HeadersCard(
                        headers = headers,
                        expanded = headersExpanded,
                        onToggle = { headersExpanded = !headersExpanded },
                        onCopy = {
                            clipboard.setText(AnnotatedString(headers.joinToString("\n") { (n, v) -> "$n: ${v.joinToString(", ")}" }))
                        },
                    )
                }

                // Body card
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(NetstatShapes.Card)
                        .background(NetstatColors.Card),
                ) {
                    BodyCardHeader(
                        contentType = contentType,
                        bodySize = bodySize,
                        onCopy = {
                            bodyRef?.let { ref ->
                                viewModel.getBodyBytes(ref)?.let { bytes ->
                                    clipboard.setText(AnnotatedString(String(bytes, Charsets.UTF_8)))
                                }
                            }
                        },
                    )
                    CardDivider()
                    ViewToggleRow(
                        selected = viewMode,
                        onSelect = {
                            viewMode = it
                            currentMatchIndex = 0
                        },
                    )
                    if (!isRequest && viewMode == BodyViewMode.JSON) {
                        CardDivider()
                        BreadcrumbRow(path = selectedPath)
                    }
                    BodySection(
                        bodyRef = bodyRef,
                        contentType = contentType,
                        bodySize = bodySize,
                        getBodyFile = viewModel::getBodyFile,
                        getBodyBytes = viewModel::getBodyBytes,
                        viewMode = viewMode,
                        wrapLines = wrapLines,
                        searchQuery = searchQuery,
                        currentMatchIndex = currentMatchIndex,
                        onMatchesChanged = { count ->
                            matchCount = count
                            if (currentMatchIndex >= count) currentMatchIndex = 0
                        },
                        onSelectPath = { selectedPath = it },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }

            BottomSearchBar(
                query = searchQuery,
                onQueryChange = {
                    searchQuery = it
                    currentMatchIndex = 0
                },
                matchCount = matchCount,
                currentMatchIndex = currentMatchIndex,
                focused = searchFocused,
                onFocusChanged = { searchFocused = it },
                onPrev = { if (matchCount > 0) currentMatchIndex = (currentMatchIndex - 1).mod(matchCount) },
                onNext = { if (matchCount > 0) currentMatchIndex = (currentMatchIndex + 1) % matchCount },
                wrapLines = wrapLines,
                onToggleWrap = { wrapLines = !wrapLines },
            )
        }
    }
}

/** 1f status strip: "{code} {reason}" pill + duration · size. */
@Composable
private fun StatusStripCard(response: HttpResponseEntity, status: String) {
    val role = statusColors(response.statusCode, status)
    val phrase = httpReasonPhrase(response.statusCode)
    val label = if (phrase.isNotEmpty()) "${response.statusCode} $phrase" else response.statusCode.toString()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = NetstatType.BadgeLarge.copy(color = role.content),
            modifier = Modifier
                .clip(NetstatShapes.Chip)
                .background(role.container)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "${response.durationMs} ms · ${formatSize(response.size)}",
            style = NetstatType.Meta,
        )
    }
}

@Composable
private fun HeadersCard(
    headers: List<Pair<String, List<String>>>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = NetstatColors.TextSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("Headers", style = NetstatType.CardTitle)
            Spacer(Modifier.width(8.dp))
            Text(
                headers.size.toString(),
                fontFamily = MonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = NetstatColors.TextTertiary,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(NetstatColors.DividerStrong).padding(horizontal = 7.dp, vertical = 1.dp),
            )
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Default.ContentCopy,
                contentDescription = "Copy headers",
                tint = NetstatColors.TextMuted,
                modifier = Modifier.size(18.dp).clickable(onClick = onCopy),
            )
        }
        if (expanded) {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                headers.forEach { (name, values) ->
                    CardDivider()
                    HeaderRow(name = name, values = values)
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(name: String, values: List<String>) {
    val redacted = values.size == 1 && values[0] == "**"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = NetstatType.Meta.copy(color = NetstatColors.TextTertiary), modifier = Modifier.width(120.dp))
        if (redacted) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(MASKED_DOTS, style = NetstatType.Meta.copy(color = NetstatColors.TextFaint, letterSpacing = 0.12.em))
                Text(
                    "redacted",
                    style = NetstatType.Chip.copy(fontSize = 10.sp, color = RedactedFg),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(RedactedBg).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        } else {
            Text(values.joinToString(", "), style = NetstatType.Meta.copy(color = NetstatColors.TextPrimary), modifier = Modifier.weight(1f))
        }
    }
}

/** Body card header: "Body" + content-type pill + size + copy icon. */
@Composable
private fun BodyCardHeader(contentType: String?, bodySize: Long, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Body", style = NetstatType.CardTitle)
        if (!contentType.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                contentType,
                fontFamily = MonoFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = ContentTypePillContent,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(ContentTypePillBg).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        if (bodySize > 0) {
            Spacer(Modifier.width(8.dp))
            Text(formatSize(bodySize), style = NetstatType.Meta.copy(fontSize = 11.sp))
        }
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Default.ContentCopy,
            contentDescription = "Copy body",
            tint = NetstatColors.TextMuted,
            modifier = Modifier.size(18.dp).clickable(onClick = onCopy),
        )
    }
}

/** 3-way segmented control: JSON | Raw | Hex, preceded by a "View" label. */
@Composable
private fun ViewToggleRow(selected: BodyViewMode, onSelect: (BodyViewMode) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("View", style = NetstatType.Caption)
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SegPill("JSON", selected == BodyViewMode.JSON) { onSelect(BodyViewMode.JSON) }
            SegPill("Raw", selected == BodyViewMode.RAW) { onSelect(BodyViewMode.RAW) }
            SegPill("Hex", selected == BodyViewMode.HEX) { onSelect(BodyViewMode.HEX) }
        }
    }
}

@Composable
private fun SegPill(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontFamily = MonoFamily,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        fontSize = 11.5.sp,
        color = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
        modifier = Modifier
            .clip(NetstatShapes.Chip)
            .background(if (active) NetstatColors.AccentContainer else NetstatColors.Field)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** 1f JSONPath breadcrumb: "path" label + focused line's JSONPath. */
@Composable
private fun BreadcrumbRow(path: String) {
    Row(
        modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("path", style = NetstatType.Caption)
        Text(path, style = NetstatType.Path, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Persistent bottom bar: search pill + wrap-lines button (design 1e/1f). */
@Composable
private fun BottomSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentMatchIndex: Int,
    focused: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    wrapLines: Boolean,
    onToggleWrap: () -> Unit,
) {
    Column {
        CardDivider()
        Row(
            modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val pillShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(pillShape)
                    .background(NetstatColors.Field)
                    .then(if (focused) Modifier.border(2.dp, NetstatColors.Accent, pillShape) else Modifier)
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = NetstatColors.TextTertiary, modifier = Modifier.size(18.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text("Find in body", style = NetstatType.Hint)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = NetstatType.Value.copy(fontSize = 14.sp),
                        cursorBrush = SolidColor(NetstatColors.Accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onFocusChanged(it.isFocused) },
                    )
                }
                if (query.isNotEmpty()) {
                    Text(
                        text = "${if (matchCount == 0) 0 else currentMatchIndex + 1}/$matchCount",
                        style = NetstatType.Meta,
                    )
                    CircleNavButton(Icons.Default.KeyboardArrowUp, "Previous match", onPrev)
                    CircleNavButton(Icons.Default.KeyboardArrowDown, "Next match", onNext)
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (wrapLines) NetstatColors.AccentContainer else NetstatColors.Field)
                    .clickable(onClick = onToggleWrap),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.WrapText,
                    contentDescription = "Wrap lines",
                    tint = if (wrapLines) NetstatColors.OnAccentContainer else NetstatColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CircleNavButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = NetstatColors.TextSecondary, modifier = Modifier.size(16.dp))
    }
}

/** 1px divider used between body-card sections. */
@Composable
private fun CardDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(horizontal = 16.dp)
            .background(NetstatColors.Divider))
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatusStripCardPreview() {
    NetstatTheme { StatusStripCard(response = PreviewData.response, status = "success") }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun HeadersCardPreview() {
    NetstatTheme {
        HeadersCard(
            headers = listOf(
                "Content-Type" to listOf("application/json"),
                "Authorization" to listOf("**"),
                "Cache-Control" to listOf("no-cache"),
            ),
            expanded = true,
            onToggle = {},
            onCopy = {},
        )
    }
}
