package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.di.bodyDetailFactory
import aam.netstat.internal.ui.common.BodyNoticeBanner
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.ContentTypePill
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.CountChip
import aam.netstat.internal.ui.common.DotPill
import aam.netstat.internal.ui.common.HeadersCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.NetstatSearchFab
import aam.netstat.internal.ui.common.NoticeTone
import aam.netstat.internal.ui.common.TogglePill
import aam.netstat.internal.ui.common.aboveSystemBottom
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatElapsed
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.renderers.BodyView
import aam.netstat.internal.ui.detail.renderers.HEX_LABEL
import aam.netstat.internal.ui.detail.renderers.JsonRenderer
import aam.netstat.internal.ui.detail.renderers.RAW_LABEL
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Height the floating search card steals from the code area while it is open (design 3d). */
private val SearchBarInset = 100.dp

/**
 * How far the status strip and the headers card have been scrolled out of the way.
 *
 * The two of them and the body card are one scrolling surface, but only in the sense the user
 * cares about: the body keeps its own scroll (it is a lazy list over a file that does not fit in
 * memory, so it cannot become items of somebody else's list, and a registered [BodyRenderer]
 * brings a scroll container this screen has never seen). What joins them is nested scroll — an
 * upward drag anywhere is spent on the header chunk first, and only what is left over reaches the
 * body. The column holding all three is measured taller than the screen by exactly the chunk's
 * height and slid up, so the body card is a full viewport tall from the start and never resizes
 * mid-gesture.
 *
 * Two gestures arrive, and both end here: a drag over the body's own scroll region comes in
 * through [connection], a drag anywhere else through [scrollableDelta] — which is what keeps the
 * headers reachable over a body that does not scroll at all (an image, or a 204 with nothing in
 * it). Expanding again is not [connection]'s business: scrolling back down belongs to the body
 * until it reaches its own top, and the leftover past that arrives as post-scroll.
 */
private class CollapsingHeaderState {

    /**
     * Height of the header chunk — everything the body can be scrolled over. Deliberately not
     * snapshot state: [CollapsingHeaderLayout] writes it during measurement and only the gestures
     * read it, so making it observable would buy an invalidation nobody wants.
     */
    var maxOffset: Int = 0
        private set

    /** How much of it is currently hidden, 0 (open) to [maxOffset] (fully out of the way). */
    var offset by mutableFloatStateOf(0f)
        private set

    fun measured(height: Int) {
        maxOffset = height
        offset = offset.coerceIn(0f, height.toFloat())
    }

    /** Puts the headers away with no gesture — what opening the search card does. */
    fun collapse() {
        offset = maxOffset.toFloat()
    }

    /** Takes what the headers can use out of [delta] and reports it; the rest is the body's. */
    fun scrollableDelta(delta: Float): Float {
        val next = (offset - delta).coerceIn(0f, maxOffset.toFloat())
        val used = -(next - offset)
        offset = next
        return used
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y >= 0f) Offset.Zero else Offset(0f, scrollableDelta(available.y))

        // What the body could not spend scrolling back down — it is already at its top. Whatever
        // the enclosing scrollable took is deducted before this runs, so nothing is spent twice.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y <= 0f) Offset.Zero else Offset(0f, scrollableDelta(available.y))
    }

    companion object {
        /** Restored across a rotation as a raw offset: [measured] clamps it to the new height. */
        val Saver = Saver<CollapsingHeaderState, Float>(
            save = { it.offset },
            restore = { CollapsingHeaderState().apply { offset = it } },
        )
    }
}

/**
 * [header] over [body], where the header is as tall as it wants and the body is exactly one
 * viewport, both sliding up by [CollapsingHeaderState.offset].
 *
 * One measure pass, and that is the point. Expressed as a Column it takes two: the header's height
 * is what the column has to add to the screen, so the column cannot be sized until the header is
 * measured, and reporting that height back through `onSizeChanged` does not work — the size a
 * layout node reports is clamped to the constraints it was given, so a header taller than the slot
 * reports its own truncation, the body's share comes out as zero, and the screen ends at the last
 * header row with nothing under it. Measuring both here sidesteps the feedback entirely.
 */
@Composable
private fun CollapsingHeaderLayout(
    state: CollapsingHeaderState,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    Layout(contents = listOf(header, body), modifier = modifier) { (headerOnly, bodyOnly), constraints ->
        val headerPlaceable = headerOnly.first()
            .measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val bodyPlaceable = bodyOnly.first()
            .measure(constraints.copy(minHeight = constraints.maxHeight, maxHeight = constraints.maxHeight))
        state.measured(headerPlaceable.height)
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Read in placement, not measurement: a drag re-places, it does not re-measure.
            val offset = state.offset.roundToInt()
            headerPlaceable.place(0, -offset)
            bodyPlaceable.place(0, headerPlaceable.height - offset)
        }
    }
}

@Composable
internal fun BodyDetailScreen(
    transactionId: Long,
    type: String,
    onBack: () -> Unit,
    viewModel: BodyDetailViewModel = viewModel(
        key = "body-$transactionId-$type",
        factory = bodyDetailFactory(transactionId, type),
    ),
) {
    val detail by viewModel.detail.collectAsState()
    val payload by viewModel.payload.collectAsState()
    val isRequest = viewModel.isRequest
    val currentDetail = detail
    if (currentDetail == null || payload.loading) {
        // Never bail out before the chrome: a slow read used to leave a blank screen with no app
        // bar and no way back but the system gesture (every sibling screen shows bar + spinner).
        NetstatDetailScaffold(
            title = if (isRequest) "Request" else "Response",
            onBack = onBack,
            loading = true,
        ) {}
        return
    }
    val request = currentDetail.request
    val response = currentDetail.response
    val bodySize = if (isRequest) request?.size ?: 0L else response?.size ?: 0L
    val headers = payload.headers

    val copy = rememberCopyAction()
    val state = viewModel.view
    val headerScroll = rememberSaveable(saver = CollapsingHeaderState.Saver) { CollapsingHeaderState() }

    // Design 2x — nothing was captured to render: the toolbar, the notices and the search
    // affordances all drop away and the header states the status that explains the absence.
    val hasBody = payload.hasBody
    val emptyStatusLabel = if (isRequest) null else emptyBodyStatusLabel(response?.statusCode)

    val views = payload.views
    // The pills a body can be read as change with the body, not with the screen: point the state at
    // the first one, and drop a selection this payload has no pill for.
    LaunchedEffect(views) {
        state.defaultView(views.firstOrNull()?.label)
        state.reconcileView(views.map { it.label })
    }
    val view = views.firstOrNull { it.label == state.selectedLabel } ?: views.firstOrNull()

    val requestLine = request?.let { "${it.method} ${it.path}" } ?: ""
    val copyBody = {
        viewModel.copyBody { body ->
            copy(body, if (isRequest) "Request body copied" else "Response body copied")
        }
    }

    // Search follows the selected view, not the body: the hex dump (2b/2g) and the image preview
    // (2c) have nothing to search, so their chunks show neither the FAB nor the search card.
    // A response still arriving (design 3m). Derived from the row, never from the bytes: a stream
    // that ended and one that is between events are byte-identical on disk.
    val streaming = !isRequest &&
        currentDetail.transaction.kind == TransactionKind.SSE &&
        currentDetail.transaction.closedAt == null &&
        currentDetail.transaction.status != "failed"

    val canSearch = hasBody && view?.supportsSearch() == true
    val searchActive = state.searchOpen && canSearch

    // Searching is about the body, not the metadata over it — and the jump to a match is a
    // programmatic scroll, which does not travel through nested scroll, so a row still behind the
    // header chunk would stay behind it. Put the chunk away as the card opens.
    LaunchedEffect(searchActive) { if (searchActive) headerScroll.collapse() }

    NetstatDetailScaffold(
        title = if (isRequest) "Request" else "Response",
        subtitle = requestLine,
        onBack = onBack,
        // Lifted above the floating search card / FAB (design 2k shows it above the bar).
        snackbarModifier = Modifier.padding(bottom = if (searchActive) 120.dp else 84.dp),
        actions = {
            NetstatOverflowAction { dismiss ->
                NetstatMenuItem(
                    text = "Copy body",
                    enabled = hasBody,
                    onClick = { dismiss(); copyBody() },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // So the search bar's imePadding() below adds the keyboard inset only, not the
                // navigation-bar inset the Scaffold already applied.
                .consumeWindowInsets(innerPadding)
                // The column below is taller than this box by the header chunk; without this it
                // would draw over the app bar and under the search card while it slides.
                .clipToBounds()
                // Order matters: nestedScroll first makes the connection the parent of scrollable,
                // so a body list's leftovers reach scrollable (which expands the headers) and are
                // reported consumed — never spent twice.
                .nestedScroll(headerScroll.connection)
                .scrollable(
                    state = rememberScrollableState { delta -> headerScroll.scrollableDelta(delta) },
                    orientation = Orientation.Vertical,
                ),
        ) {
            CollapsingHeaderLayout(
                state = headerScroll,
                // Horizontal only. The gap over the first card is the header chunk's own top
                // padding, because the chunk slides up behind the app bar and is clipped there:
                // padding the layout instead left the chunk sitting 14dp low, so its last 14dp
                // never cleared the clip edge and a sliver of the headers card stayed on screen.
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                header = {
                    Column(
                        // The 12dp gap belongs to the chunk, not between it and the body: a collapse
                        // that left the gap behind would park the body card 12dp below the top.
                        modifier = Modifier.padding(top = 14.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!isRequest && response != null) {
                            StatusStripCard(
                                response = response,
                                status = currentDetail.transaction.status,
                                streaming = streaming,
                                streamedFor = currentDetail.transaction.let { it.closedAt?.minus(it.timestamp) },
                                startedAt = currentDetail.transaction.timestamp,
                            )
                        }
                        HeadersCard(
                            headers = headers,
                            expanded = state.headersExpanded,
                            onToggle = { state.toggleHeaders() },
                            // Nothing to copy and nothing to say it copied — the affordance goes with the rows.
                            trailing = if (headers.isEmpty()) {
                                null
                            } else {
                                {
                                    CopyIconButton(
                                        contentDescription = "Copy headers",
                                        onClick = {
                                            copy(headers.joinToString("\n") { (n, v) -> "$n: ${v.joinToString(", ")}" }, "Headers copied")
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
                body = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(NetstatShapes.Card)
                            .background(NetstatColors.Card),
                    ) {
                        BodyCardHeader(
                            contentType = payload.contentType,
                            bodySize = bodySize,
                            hasBody = hasBody,
                            emptyLabel = emptyStatusLabel,
                            onCopy = { copyBody() },
                        )
                        // 2x: with nothing to render there is no view to pick and no notice to give —
                        // the card is its header over the empty state and nothing else.
                        if (hasBody && view != null) {
                            when {
                                // Only while the unsearchable hex view is up: on Raw the search bar
                                // comes back, and a notice denying it would contradict the screen.
                                payload.binary && !canSearch -> BodyNoticeBanner(
                                    tone = NoticeTone.Neutral,
                                    icon = Icons.Outlined.SearchOff,
                                    text = "Search is not available for binary content. " +
                                        "Register a renderer to decode ${decoderHint(payload.contentType)}.",
                                )
                                payload.fellBackToText -> BodyNoticeBanner(
                                    tone = NoticeTone.Warning,
                                    icon = Icons.Outlined.Info,
                                    text = "Too large for the JSON tree — showing plain text. Search still works.",
                                )
                            }
                            CardRowDivider()
                            ViewToggleRow(
                                views = views,
                                selected = view.label,
                                onSelect = { state.selectView(it) },
                                showWrap = view.supportsWrap(),
                                wrapLines = state.wrapLines,
                                onToggleWrap = { state.toggleWrap() },
                            )
                        }
                        BodySection(
                            view = view ?: BodyView(RAW_LABEL, null),
                            bytes = payload.bytes,
                            file = payload.file,
                            state = state,
                            json = viewModel.json,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            bottomInset = (if (searchActive) SearchBarInset else 0.dp) + systemBottomInset(),
                            showLineFooter = view?.label == TEXT_LABEL,
                            emptyTitle = emptyBodyTitle(isRequest),
                            emptyMessage = emptyBodyMessage(
                                isRequest = isRequest,
                                statusCode = response?.statusCode,
                                contentLength = payload.contentLength,
                            ),
                            streaming = streaming,
                        )
                    }
                },
            )

            if (searchActive) {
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
                    // The bar auto-focuses, so without this the keyboard it raises would cover the
                    // field, the match counter and the prev/next buttons it just opened.
                    modifier = Modifier.align(Alignment.BottomCenter).aboveSystemBottom().padding(12.dp),
                )
            } else if (canSearch) {
                NetstatSearchFab(
                    onClick = { state.openSearch() },
                    contentDescription = "Search body",
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .aboveSystemBottom()
                        .padding(end = 16.dp, bottom = 20.dp),
                )
            }
        }
    }
}

/**
 * The floating search card of 1f/3d/3e: an elevated radius-18 surface over the code area with a
 * 52dp query row (count, prev, next, close) and an options row — "Aa" case, ".*" regex and the
 * faint right-aligned mode label.
 */
@Composable
private fun BodySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchCount: Int,
    currentMatchIndex: Int,
    options: BodySearchOptions,
    onOptionsChange: (BodySearchOptions) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(12.dp, NetstatShapes.Floating)
            .background(NetstatColors.Screen),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = NetstatColors.TextTertiary,
                modifier = Modifier.size(18.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("Find in body", style = NetstatType.Hint)
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = NetstatType.Value.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(NetstatColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onNext() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            Text(
                text = "${if (matchCount == 0) 0 else currentMatchIndex + 1}/$matchCount",
                style = NetstatType.Meta,
            )
            CircleNavButton(Icons.Default.KeyboardArrowUp, "Previous match", onPrev)
            CircleNavButton(Icons.Default.KeyboardArrowDown, "Next match", onNext)
            CircleNavButton(Icons.Default.Close, "Close search", onClose, size = 36.dp, iconSize = 19.dp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            TogglePill(text = "Aa", active = options.caseSensitive, onClick = { onOptionsChange(options.copy(caseSensitive = !options.caseSensitive)) }, height = 34.dp, fontSize = 12.sp, showCheck = true)
            TogglePill(text = ".*", active = options.regex, onClick = { onOptionsChange(options.copy(regex = !options.regex)) }, height = 34.dp, fontSize = 12.sp, showCheck = true)
            Spacer(Modifier.weight(1f))
            Text(options.modeLabel, style = NetstatType.Caption)
        }
    }
}

/**
 * 1f status strip: "{code} {reason}" pill + duration · size.
 *
 * A stream (3m) replaces both halves: the code says 200 from the first byte and stays there for
 * minutes, so what matters is that it is still open and how long it has been — the "● STREAMING"
 * pill and a running age, or the lifetime it ended up with.
 */
@Composable
private fun StatusStripCard(
    response: HttpResponseEntity,
    status: String,
    streaming: Boolean = false,
    streamedFor: Long? = null,
    startedAt: Long = 0L,
) {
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
        if (streaming) {
            DotPill("STREAMING", RolePalette.Green, fontSize = 12.sp)
        } else {
            Text(
                text = label,
                style = NetstatType.BadgeLarge.copy(color = role.content),
                modifier = Modifier
                    .clip(NetstatShapes.Chip)
                    .background(role.container)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        val meta = when {
            streaming -> "${streamAge(startedAt)} · ${formatSize(response.size)}"
            streamedFor != null -> "${formatDuration(streamedFor)} · ${formatSize(response.size)}"
            else -> "${response.durationMs} ms · ${formatSize(response.size)}"
        }
        Text(text = meta, style = NetstatType.Meta)
    }
}

/** Ticks the open stream's age in the status strip. */
@Composable
private fun streamAge(startedAt: Long): String {
    var now by remember(startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return formatElapsed((now - startedAt).coerceAtLeast(0L))
}

/**
 * Body card header: "Body" + content-type pill + size + copy icon. With no body (2x) the pair is
 * replaced by [emptyLabel] — the status that explains the absence, e.g. "204 No Content" — and the
 * copy affordance goes away rather than copying nothing.
 */
@Composable
private fun BodyCardHeader(
    contentType: String?,
    bodySize: Long,
    hasBody: Boolean,
    emptyLabel: String?,
    onCopy: () -> Unit,
) {
    CardSectionHeader(
        title = "Body",
        badge = {
            if (!hasBody) {
                emptyLabel?.let { CountChip(it) }
            } else {
                if (!contentType.isNullOrBlank()) ContentTypePill(shortContentType(contentType))
                if (bodySize > 0) Text(formatSize(bodySize), style = NetstatType.Meta.copy(fontSize = 11.sp))
            }
        },
        trailing = if (!hasBody) {
            null
        } else {
            { CopyIconButton(contentDescription = "Copy body", onClick = onCopy) }
        },
    )
}

/**
 * The body toolbar: the view pills the content type resolved to, and the 30dp wrap-lines button at
 * the right end (design 1e/1f/2e/2f — hidden for hex, image and form views).
 */
@Composable
private fun ViewToggleRow(
    views: List<BodyView>,
    selected: String,
    onSelect: (String) -> Unit,
    showWrap: Boolean,
    wrapLines: Boolean,
    onToggleWrap: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            views.forEach { entry ->
                TogglePill(entry.label, entry.label == selected, onClick = { onSelect(entry.label) })
            }
        }
        Spacer(Modifier.weight(1f))
        if (showWrap) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(NetstatShapes.Chip)
                    .background(if (wrapLines) NetstatColors.AccentContainer else NetstatColors.Field)
                    .clickable(onClick = onToggleWrap),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.WrapText,
                    contentDescription = "Wrap lines",
                    tint = if (wrapLines) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun CircleNavButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 34.dp,
    iconSize: androidx.compose.ui.unit.Dp = 17.dp,
) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = NetstatColors.TextSecondary, modifier = Modifier.size(iconSize))
    }
}

/** Views whose content is text the wrap toggle can reflow (2b/2c/2d hide the button). */
private fun BodyView.supportsWrap(): Boolean =
    label == RAW_LABEL || label == TEXT_LABEL || renderer?.supportsWrap == true

/**
 * The pill label for a content type: parameters dropped, and long `application/…` types shown by
 * subtype so they still fit next to "Body" — "application/x-www-form-urlencoded" reads
 * "x-www-form-urlencoded" (2d) while "application/x-protobuf" stays whole (2g).
 */
private fun shortContentType(contentType: String): String {
    val base = contentType.substringBefore(';').trim()
    if (base.length <= 24) return base
    val subtype = base.substringAfter('/', "")
    return subtype.ifEmpty { base }
}

/** What 2g's notice suggests writing a renderer for, derived from the content type. */
private fun decoderHint(contentType: String?): String {
    val base = contentType.orEmpty().substringBefore(';').substringAfter('/').removePrefix("x-")
    return base.ifBlank { "this format" }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatusStripCardPreview() {
    NetstatTheme { StatusStripCard(response = PreviewData.response, status = "success") }
}

/** Design 2x — the body card of a 204: status chip in the header, no toolbar, no copy. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 300)
@Composable
private fun EmptyBodyCardPreview() {
    NetstatTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .clip(NetstatShapes.Card)
                .background(NetstatColors.Card),
        ) {
            BodyCardHeader(
                contentType = null,
                bodySize = 0L,
                hasBody = false,
                emptyLabel = emptyBodyStatusLabel(204),
                onCopy = {},
            )
            EmptyBodyState(
                title = emptyBodyTitle(isRequest = false),
                modifier = Modifier.weight(1f),
                message = emptyBodyMessage(isRequest = false, statusCode = 204, contentLength = "0"),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ViewToggleRowPreview() {
    NetstatTheme {
        Column {
            ViewToggleRow(
                views = listOf(BodyView("JSON", JsonRenderer()), BodyView(RAW_LABEL, null), BodyView(HEX_LABEL, null)),
                selected = "JSON",
                onSelect = {},
                showWrap = true,
                wrapLines = true,
                onToggleWrap = {},
            )
            ViewToggleRow(
                views = listOf(BodyView(HEX_LABEL, null), BodyView(RAW_LABEL, null)),
                selected = HEX_LABEL,
                onSelect = {},
                showWrap = false,
                wrapLines = false,
                onToggleWrap = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 240)
@Composable
private fun BodySearchBarPreview() {
    NetstatTheme {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(12.dp)) {
            BodySearchBar(
                query = "name",
                onQueryChange = {},
                matchCount = 17,
                currentMatchIndex = 2,
                options = BodySearchOptions(),
                onOptionsChange = {},
                onPrev = {},
                onNext = {},
                onClose = {},
            )
            BodySearchBar(
                query = "\"name\":\\s",
                onQueryChange = {},
                matchCount = 4,
                currentMatchIndex = 0,
                options = BodySearchOptions(caseSensitive = true, regex = true),
                onOptionsChange = {},
                onPrev = {},
                onNext = {},
                onClose = {},
            )
        }
    }
}

