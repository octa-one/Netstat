package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.FeedStats
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.di.transactionListFactory
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatContentInsetsNoTopBar
import aam.netstat.internal.ui.common.NetstatSearchFab
import aam.netstat.internal.ui.common.NetstatSnackbarHost
import aam.netstat.internal.ui.common.aboveSystemBottom
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatElapsed
import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.delay

/**
 * The transaction list (design 1b) and every state it morphs into: paused capture (2p), search
 * typed / focused (1h, 1k), empty results (2v, 2w), the destructive clear-all confirmation (2q),
 * the overflow menu (3h), the saved-presets sheet (2n) and the socket-scoped frame list (3i).
 */
@Composable
internal fun TransactionListScreen(
    onTransactionClick: (Long) -> Unit,
    onWebSocketClick: (Long) -> Unit = {},
    onFrameClick: (Long) -> Unit = {},
    /** Opens the response body of the stream one of its events belongs to (3L → 3m). */
    onStreamBodyClick: (Long) -> Unit = {},
    /** Set when the screen was opened by the notification's Clear action (2o → 2q). */
    requestClearAll: Boolean = false,
    onClearAllRequestHandled: () -> Unit = {},
    /** Set when the app was launched with a preset string — the list opens filtered by it. */
    launchPreset: String? = null,
    onLaunchPresetHandled: () -> Unit = {},
    /**
     * Set when a detail screen sent the user back here to see one connection's entries — a socket's
     * frames (3i/3k) or a stream's events (3L).
     */
    scopedId: Long? = null,
    scopedName: String? = null,
    scopedIsStream: Boolean = false,
    onScopeHandled: () -> Unit = {},
    viewModel: TransactionListViewModel = viewModel(factory = transactionListFactory()),
) {
    val pagingItems = viewModel.transactions.collectAsLazyPagingItems()
    val filterState by viewModel.filterState.collectAsState()
    val allTags by viewModel.allTags.collectAsState(initial = emptyList())
    // The clear-all dialog names the whole capture, not the filtered slice the header counts.
    val capturedCount by viewModel.transactionCount.collectAsState(initial = 0)
    val resultCount by viewModel.resultCount.collectAsState()
    val feedStats by viewModel.feedStats.collectAsState()
    val capturedKinds by viewModel.capturedKinds.collectAsState(initial = emptyList())
    val omittedBodies by viewModel.omittedBodies.collectAsState(initial = 0)
    val operationNames by viewModel.operationNames.collectAsState(initial = emptyList())
    val scopeMessageTypes by viewModel.scopeMessageTypes.collectAsState()
    val scopeEventNames by viewModel.scopeEventNames.collectAsState()
    val scopedStream by viewModel.scopedStream.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val presets by viewModel.presets.collectAsState()
    val builtInPresets by viewModel.builtInPresets.collectAsState()
    // The header badge and the search card's suggestions treat both kinds as one list — a preset is
    // a preset when you are reaching for one; only the sheet, where they are managed, keeps them
    // apart. Names are unique across both, so this concatenation cannot repeat one.
    val allPresets = remember(presets, builtInPresets) { presets + builtInPresets }
    val paused by viewModel.paused.collectAsState()
    val snackbar = LocalNetstatSnackbar.current

    val searchText by viewModel.searchText.collectAsState()
    val searchOpen by viewModel.searchOpen.collectAsState()
    val sheet by viewModel.sheet.collectAsState()
    // Focus is the one piece of search state that stays here: it describes where the cursor is
    // right now, and a rotation dismisses the keyboard anyway.
    var searchFocused by remember { mutableStateOf(false) }

    val isEmpty = pagingItems.itemCount == 0 &&
        pagingItems.loadState.refresh is LoadState.NotLoading
    val hasActiveQuery = searchText.isNotBlank() || filterState.isConstrained()
    val isEmptySetup = isEmpty && !hasActiveQuery
    val searchActive = searchText.isNotBlank()

    // 3i: scope the list to one connection, undoably. Reached either by tapping a frame row's
    // socket chip or by "View all N frames" on the socket screen, which sends the user back here.
    val scopeToConnection = { scopeId: Long, name: String, isStream: Boolean ->
        val previous = filterState
        val prefix = if (isStream) "stream" else "socket"
        viewModel.scopeToConnection(scopeId, name, isStream)
        snackbar.show(
            message = "Filtered to $prefix:$name",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { viewModel.updateFilter(previous) },
        )
    }

    LaunchedEffect(scopedId, scopedName, scopedIsStream) {
        if (scopedId != null) {
            scopeToConnection(scopedId, scopedName.orEmpty(), scopedIsStream)
            onScopeHandled()
        }
    }

    // The notification's Clear action opens the app on 2q rather than wiping the capture silently.
    LaunchedEffect(requestClearAll) {
        if (requestClearAll) {
            viewModel.openSheet(ListSheet.ConfirmClearAll)
            onClearAllRequestHandled()
        }
    }

    // Netstat.show(context, preset) — the list opens already filtered. Nothing is saved and no
    // sheet is opened over it; the preset was an argument to this launch, not a new preset, and the
    // Saved sheet is a tap away if the user wants to keep it. Undo rides on the snackbar, so the
    // filter that appeared unasked can be taken back.
    LaunchedEffect(launchPreset) {
        val text = launchPreset ?: return@LaunchedEffect
        onLaunchPresetHandled()
        val result = parsePresetString(text)
        if (result.isApplicable) {
            val previous = filterState
            viewModel.updateFilter(result.filter.copy(searchQuery = previous.searchQuery))
            snackbar.show(
                message = result.name?.let { "Filtered by “$it”" } ?: "Preset applied",
                actionLabel = "Undo",
                showCheck = false,
                onAction = { viewModel.updateFilter(previous) },
            )
        } else {
            // A half-understood preset is not applied at all — a filter that hid the wrong traffic
            // would be read as "nothing was captured".
            snackbar.show(
                message = result.errors.firstOrNull()?.message ?: "That preset string is empty.",
                showCheck = false,
            )
        }
    }

    Scaffold(containerColor = NetstatColors.Screen, contentWindowInsets = NetstatContentInsetsNoTopBar) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1i: the header stays even with nothing captured (faint "0 requests") — it carries
                // the kebab, and without it Resume / Export / Presets / Clear are unreachable after
                // pausing and clearing.
                ListStatHeader(
                    stat = listStat(
                        filter = filterState,
                        stats = feedStats,
                        resultCount = resultCount,
                        stream = scopedStream,
                    ),
                    onExport = { viewModel.openSheet(ListSheet.Export) },
                    onClearAll = { viewModel.openSheet(ListSheet.ConfirmClearAll) },
                    paused = paused,
                    presetCount = allPresets.size,
                    onSavedPresets = { viewModel.openSheet(ListSheet.Presets) },
                    onTogglePause = { viewModel.togglePause() },
                )

                // 2p: capture stopped — the list is frozen until Resume.
                if (paused) {
                    PausedBanner(onResume = { viewModel.togglePause() })
                }

                if (isEmptySetup) {
                    // 1i: nothing captured and nothing filtered — no chips and no search to run,
                    // just the setup guidance under the header.
                    NetstatEmptyState(modifier = Modifier.weight(1f).fillMaxWidth())
                    return@Column
                }

                FilterChipBar(
                    filterState = filterState,
                    availableTags = allTags,
                    onFilterChanged = { viewModel.updateFilter(it) },
                    onMoreFilters = { viewModel.openSheet(ListSheet.MoreFilters) },
                    countFor = { viewModel.countFor(it) },
                    availableKinds = remember(capturedKinds) {
                        buildSet {
                            if (capturedKinds.any { it != TransactionKind.SSE }) add(TransactionKind.GRAPHQL)
                            if (TransactionKind.SSE in capturedKinds) add(TransactionKind.SSE)
                        }
                    },
                    operationNames = operationNames,
                    messageTypes = scopeMessageTypes,
                    eventNames = scopeEventNames,
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isEmpty && hasActiveQuery) {
                        // 2v (search found nothing) / 2w (filters match nothing)
                        NetstatNoResults(
                            query = searchText,
                            filterState = filterState,
                            onClearSearch = { viewModel.clearSearch() },
                            onClearFilters = {
                                viewModel.updateFilter(FilterState(searchQuery = filterState.searchQuery))
                                snackbar.show("Filters cleared")
                            },
                            omittedBodies = omittedBodies,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            // 88dp clears the search FAB; the system inset on top of it clears the
                            // navigation bar the feed now scrolls under.
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 6.dp,
                                bottom = 88.dp + systemBottomInset(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                // Every entry now lives in one table, so its id is unique across
                                // transactions, frames and events — no composite key needed.
                                count = pagingItems.itemCount,
                                key = { index -> pagingItems[index]?.id ?: index },
                            ) { index ->
                                pagingItems[index]?.let { summary ->
                                    // 1h: a hit in a header or a body is invisible on the card, so
                                    // the row says where it was instead of looking like a misfire.
                                    val match = if (searchActive && !summary.isSubEntry) {
                                        produceState<SearchMatch?>(null, summary.id, searchText) {
                                            value = viewModel.matchFor(summary.id)
                                        }.value
                                    } else {
                                        null
                                    }
                                    TransactionListItem(
                                        summary = summary,
                                        onClick = {
                                            when {
                                                summary.isFrame -> onFrameClick(summary.id)
                                                summary.isWebSocket -> onWebSocketClick(summary.id)
                                                // An event has no screen of its own: it is one slice
                                                // of a body, so it opens the stream that produced it
                                                // (3m), where the joined text and the raw bytes are.
                                                summary.isStreamEvent ->
                                                    summary.parentId?.let { onStreamBodyClick(it) }
                                                else -> onTransactionClick(summary.id)
                                            }
                                        },
                                        searchQuery = searchText.ifBlank { null },
                                        match = match,
                                        onScopeClick = { id, name, isStream -> scopeToConnection(id, name, isStream) },
                                        scoped = filterState.isScoped(),
                                    )
                                }
                            }

                            // 3L closes the event list with the stream's own beginning, so the
                            // oldest thing on screen is the handshake the events belong to.
                            scopedStream?.let { stream ->
                                item(key = "stream_opened") { StreamOpenedRow(stream) }
                            }
                        }
                    }
                }
            }

            // 1b: search is a bottom-right FAB that expands into the 1h / 1k card. Both float over
            // the list rather than shrinking it, so the results stay visible behind the card.
            if (!isEmptySetup) {
                if (searchOpen) {
                    ListSearchCard(
                        query = searchText,
                        resultCount = resultCount,
                        focused = searchFocused,
                        recents = recentSearches,
                        onQueryChange = { text -> viewModel.onSearchTextChange(text) },
                        onSubmit = { text -> if (text.isNotBlank()) viewModel.recordSearch(text) },
                        onClose = {
                            searchFocused = false
                            viewModel.closeSearch()
                        },
                        onFocusChanged = { searchFocused = it },
                        onPickRecent = { query ->
                            viewModel.onSearchTextChange(query)
                            viewModel.recordSearch(query)
                        },
                        onClearRecents = { viewModel.clearSearchHistory() },
                        // The card carries the keyboard inset itself now: lifting the whole Box
                        // for it would have shortened the feed instead of letting it run behind.
                        modifier = Modifier.align(Alignment.BottomCenter).aboveSystemBottom(),
                    )
                } else {
                    NetstatSearchFab(
                        onClick = { viewModel.openSearch() },
                        contentDescription = "Search requests",
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .aboveSystemBottom()
                            .padding(end = 16.dp, bottom = 20.dp),
                    )
                }
            }

            // 2k / 3i: copy + undo confirmations float above the search card.
            NetstatSnackbarHost(
                state = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp),
            )
        }
    }

    when (val open = sheet) {
        is ListSheet.MoreFilters -> {
            val draft by viewModel.draftFilter.collectAsState()
            val draftCount by viewModel.draftCount.collectAsState()
            MoreFiltersSheet(
                filterState = draft,
                onFilterChanged = { viewModel.updateDraft(it) },
                resultCount = draftCount,
                onApply = { newFilter ->
                    viewModel.updateFilter(newFilter)
                    viewModel.closeSheet()
                },
                onDismiss = { viewModel.closeSheet() },
            )
        }

        is ListSheet.Presets -> SavedPresetsSheet(
            presets = presets,
            builtIns = builtInPresets,
            activeFilter = filterState,
            countFor = { viewModel.countFor(it) },
            onApply = { preset ->
                viewModel.updateFilter(preset)
                viewModel.closeSheet()
            },
            onSave = { name ->
                viewModel.savePreset(name)
                snackbar.show("Preset “$name” saved")
            },
            // Deletes are immediate and undoable; the sheet hosts that snackbar itself.
            onDelete = { name -> viewModel.deletePreset(name) },
            onRestore = { preset -> viewModel.restorePreset(preset) },
            // One sheet at a time: the saved list steps aside for the share / import sheet and the
            // user returns to the list, not to a stack of sheets.
            onShare = { preset -> viewModel.openSheet(ListSheet.SharePreset(preset)) },
            onImport = { viewModel.openSheet(ListSheet.ImportPreset) },
            onDismiss = { viewModel.closeSheet() },
        )

        is ListSheet.SharePreset -> SharePresetSheet(
            name = open.preset.first,
            filter = open.preset.second,
            onCopied = { message -> snackbar.show(message) },
            onDismiss = { viewModel.closeSheet() },
        )

        is ListSheet.ImportPreset -> ImportPresetSheet(
            capturedCount = capturedCount,
            takenNames = allPresets.mapTo(mutableSetOf()) { it.first },
            countFor = { viewModel.countFor(it) },
            // "Apply once" leaves nothing behind — the filters are on screen and that is all.
            onApply = { filter ->
                viewModel.updateFilter(filter.copy(searchQuery = filterState.searchQuery))
                viewModel.closeSheet()
                snackbar.show("Preset applied")
            },
            onApplyAndSave = { name, filter ->
                viewModel.savePreset(name, filter)
                viewModel.updateFilter(filter.copy(searchQuery = filterState.searchQuery))
                viewModel.closeSheet()
                snackbar.show("Preset “$name” saved")
            },
            onDismiss = { viewModel.closeSheet() },
        )

        is ListSheet.Export -> ExportSheet(
            filterState = filterState,
            onDismiss = { viewModel.closeSheet() },
            onExported = { message -> snackbar.show(message) },
        )

        is ListSheet.ConfirmClearAll -> ClearAllDialog(
            transactionCount = capturedCount,
            onConfirm = {
                viewModel.clearAll()
                snackbar.show("All transactions cleared")
            },
            onDismiss = { viewModel.closeSheet() },
        )

        null -> Unit
    }
}

/**
 * What the header counts, which follows what the list is showing: the capture as a whole (1b), the
 * protocol it was narrowed to (3c/3j), or the connection it was scoped to (3i/3k/3L).
 */
@Composable
private fun listStat(
    filter: FilterState,
    stats: FeedStats,
    resultCount: Int?,
    stream: StreamScope?,
): ListStat = when {
    // 3L — one stream's events, with its age still running when it is.
    filter.scopeIsStream -> ListStat(
        count = resultCount ?: stream?.eventCount ?: 0,
        noun = "events",
        glyph = Icons.Default.RssFeed,
        tone = RolePalette.Amber.content,
        trailing = stream?.let {
            if (it.isOpen) "live · ${liveAge(it.openedAt)}" else formatDuration(it.closedAt!! - it.openedAt)
        },
        trailingLive = stream?.isOpen == true,
        trailingTone = if (stream?.isOpen == true) RolePalette.Green.content else NetstatColors.TextMuted,
    )

    // 3i / 3k — one socket's frames.
    filter.scopeId != null || filter.isScoped() -> ListStat(
        count = resultCount ?: 0,
        noun = when (filter.frameDirection) {
            "sent" -> "sent"
            "received" -> "received"
            else -> "frames"
        },
        glyph = Icons.Default.Link,
        tone = RolePalette.Teal.content,
        trailing = filter.scopeName,
    )

    // 3c — the noun follows the filter: under GraphQL these are operations, and the count beside
    // them is bodies carrying `errors`, which is a different failure from an HTTP one.
    filter.kind == TransactionKind.GRAPHQL -> ListStat(
        count = stats.operations,
        noun = if (stats.operations == 1) "operation" else "operations",
        secondaryCount = stats.operationErrors.takeIf { it > 0 },
        secondaryNoun = "with errors",
        secondaryTone = NetstatColors.Warning,
    )

    // 3j — streams, and how many of them are still receiving.
    filter.kind == TransactionKind.SSE -> ListStat(
        count = stats.streams,
        noun = if (stats.streams == 1) "stream" else "streams",
        secondaryCount = stats.liveStreams.takeIf { it > 0 },
        secondaryNoun = "streaming",
        secondaryTone = RolePalette.Green.content,
    )

    else -> requestStat(stats.total, stats.errors)
}

/** Ticks the header's "live · 34s" for as long as the scoped stream stays open. */
@Composable
private fun liveAge(openedAt: Long): String {
    var now by remember(openedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(openedAt) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return formatElapsed((now - openedAt).coerceAtLeast(0L))
}

/**
 * The pale green row 3L ends on: the request that opened the stream and the status it answered
 * with. It is the transaction itself, not an event, so it carries no chip and no size.
 */
@Composable
private fun StreamOpenedRow(stream: StreamScope) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(NetstatColors.StreamOpenBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            Icons.Default.WbSunny,
            contentDescription = null,
            tint = RolePalette.Green.content,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = listOfNotNull(
                "Stream opened",
                stream.requestLine.takeIf { it.isNotBlank() },
                stream.statusCode?.let { code ->
                    httpReasonPhrase(code).let { phrase -> if (phrase.isBlank()) "$code" else "$code $phrase" }
                },
            ).joinToString(" · "),
            style = NetstatType.BannerSubtitle.copy(fontSize = 12.sp, color = NetstatColors.StreamOpenText),
            modifier = Modifier.weight(1f),
        )
        Text(
            OPENED_AT_FORMAT.format(java.time.Instant.ofEpochMilli(stream.openedAt)),
            style = NetstatType.Meta.copy(fontSize = 11.sp, color = RolePalette.Green.content),
            maxLines = 1,
        )
    }
}

private val OPENED_AT_FORMAT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        .withZone(java.time.ZoneId.systemDefault())

private fun FilterState.isConstrained(): Boolean =
    protocol != null || kind != null || operationName != null ||
        method != null || statusCodeRange != null ||
        statusBuckets.isNotEmpty() ||
        hasError == true || includeTags.isNotEmpty() || excludeTags.isNotEmpty() ||
        searchQuery != null || isScoped() || hasActiveAdvancedFilters()
