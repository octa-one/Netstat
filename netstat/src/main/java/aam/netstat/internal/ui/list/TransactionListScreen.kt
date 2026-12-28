package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.FeedStats
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.di.transactionListFactory
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatContentInsetsNoTopBar
import aam.netstat.internal.ui.common.NetstatSearchLayer
import aam.netstat.internal.ui.common.NetstatSnackbarHost
import aam.netstat.internal.ui.common.aboveSystemBottom
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.mock.MocksBanner
import aam.netstat.internal.ui.theme.NetstatColors
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The transaction list (design 1b) and every state it morphs into: paused capture (2p), search
 * typed / focused (1h, 1k), empty results (2v, 2w), the destructive clear-all confirmation (2q),
 * the overflow menu (3h), the saved-presets sheet (2n) and the socket-scoped frame list (3i).
 */
@Composable
internal fun TransactionListScreen(
    onTransactionClick: (Long) -> Unit,
    onConnectionClick: (Long) -> Unit = {},
    onFrameClick: (Long) -> Unit = {},
    onMocks: () -> Unit = {},
    /** Set when the screen was opened by the notification's Clear action (2o → 2q). */
    requestClearAll: Boolean = false,
    onClearAllRequestHandled: () -> Unit = {},
    /** Set when the app was launched with a preset string — the list opens filtered by it. */
    launchPreset: String? = null,
    onLaunchPresetHandled: () -> Unit = {},
    /**
     * Set when a detail screen sent the user back here to see one connection's messages (3i/3k).
     */
    scopedId: Long? = null,
    scopedName: String? = null,
    scopedProtocol: String? = null,
    onScopeHandled: () -> Unit = {},
    /** A connection deleted from its own screen; a scope on it would only show an empty list. */
    deletedId: Long? = null,
    onDeletedHandled: () -> Unit = {},
    /** A connection muted from its own screen ([mutedConnectionId] is the row, for the scope check). */
    mutedConnectionKey: String? = null,
    mutedConnectionId: Long? = null,
    onMuteHandled: () -> Unit = {},
    viewModel: TransactionListViewModel = viewModel(factory = transactionListFactory()),
) {
    val pagingItems = viewModel.transactions.collectAsLazyPagingItems()
    val filterState by viewModel.filterState.collectAsState()
    val allTags by viewModel.allTags.collectAsState()
    // The clear-all dialog names the whole capture, not the filtered slice the header counts.
    val capturedCount by viewModel.transactionCount.collectAsState()
    val resultCount by viewModel.resultCount.collectAsState()
    val feedStats by viewModel.feedStats.collectAsState()
    val capturedKinds by viewModel.capturedKinds.collectAsState()
    val capturedProtocols by viewModel.capturedProtocols.collectAsState()
    val omittedBodies by viewModel.omittedBodies.collectAsState()
    val operationNames by viewModel.operationNames.collectAsState()
    val scopeLabels by viewModel.scopeLabels.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val presets by viewModel.presets.collectAsState()
    val builtInPresets by viewModel.builtInPresets.collectAsState()
    // The header badge and the search card's suggestions treat both kinds as one list — a preset is
    // a preset when you are reaching for one; only the sheet, where they are managed, keeps them
    // apart. Names are unique across both, so this concatenation cannot repeat one.
    val allPresets = remember(presets, builtInPresets) { presets + builtInPresets }
    val paused by viewModel.paused.collectAsState()
    val mocks by viewModel.mocks.collectAsState()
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

    // The feed is newest-first. While the user is at its top, arrivals come into view; scrolled
    // away, the list holds still under them. Left alone, a lazy list does only the second: it
    // anchors on the row that was first, and new rows pile up above it unseen. Only a
    // scroll decides which of the two — the anchoring itself moves the index without one, so
    // reading the index at arrival time would always say "scrolled away".
    val listState = rememberLazyListState()
    var followNewest by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(listState) {
        // True at first, so that a return to the list reads the place it was left at.
        var wasScrolling = true
        snapshotFlow {
            val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            listState.isScrollInProgress to atTop
        }.collect { (scrolling, atTop) ->
            // Left as soon as a scroll moves off the top; back only once one ends there.
            if (scrolling && !atTop) followNewest = false
            if (!scrolling && wasScrolling) followNewest = atTop
            wasScrolling = scrolling
        }
    }
    val newestId = if (pagingItems.itemCount > 0) pagingItems.peek(0)?.id else null
    LaunchedEffect(newestId) {
        // Never mid-gesture: a fling that has not ended yet has not decided anything.
        if (newestId != null && followNewest && !listState.isScrollInProgress) listState.scrollToItem(0)
    }

    // An emptied list has only its top to be at.
    LaunchedEffect(isEmpty) { if (isEmpty) followNewest = true }
    LaunchedEffect(followNewest) { viewModel.followNewest(followNewest) }
    val arrivedAbove by viewModel.arrivedAbove.collectAsState()
    // Offered from a screen down, since nearer the top is one swipe away, and then until the first row
    // is back: cards differ in height, so "a screen" is another number of them at every step, and
    // a pill that followed it blinked on a slow scroll.
    var farFromTop by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.layoutInfo.visibleItemsInfo.size }
            .collect { (first, onScreen) ->
                if (first == 0) farFromTop = false else if (first > onScreen) farFromTop = true
            }
    }
    val scope = rememberCoroutineScope()

    // Another filter or search is another list: keeping the place in the old one would open it
    // somewhere in the middle. The rows may still be the old ones here; following the newest brings
    // the new list to its top as they arrive.
    LaunchedEffect(Unit) {
        viewModel.listChanged.collectLatest {
            followNewest = true
            listState.scrollToItem(0)
        }
    }

    // 3i: scope the list to one connection, undoably. Reached either from a row's
    // long-press menu or by "View all N frames" on the socket screen, which sends the user back here.
    val scopeToConnection = { target: ScopeTarget ->
        val previous = filterState
        viewModel.scopeToConnection(target)
        snackbar.show(
            message = "Filtered to ${target.prefix}:${target.name}",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { viewModel.updateFilter(previous) },
        )
    }

    // A long press hides a chatty connection, or one kind of message, from the timeline. It is a
    // filter like any other — a removable chip — and Undo is on the snackbar for the slip of a thumb.
    val muteConnection = { key: String ->
        viewModel.muteConnection(key)
        snackbar.show(
            message = "Hiding messages from ${connectionDisplay(key)}",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { viewModel.unmuteConnection(key) },
        )
    }
    val muteMessage = { label: String ->
        viewModel.muteMessage(label)
        snackbar.show(
            message = "Hiding “$label” messages",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { viewModel.unmuteMessage(label) },
        )
    }
    val muteName = { name: String ->
        viewModel.muteName(name)
        snackbar.show(
            message = "Hiding messages about “$name”",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { viewModel.unmuteName(name) },
        )
    }

    val copy = rememberCopyAction()
    val requestMenu = RequestMenu(
        copyUrl = { url -> copy(url) },
        copyCurl = { id ->
            viewModel.curl(id) { curl ->
                if (curl != null) copy(curl) else snackbar.show("Nothing to copy", showCheck = false)
            }
        },
        onlyHost = { host ->
            val previous = filterState
            viewModel.updateFilter(previous.copy(host = host))
            snackbar.show(
                message = "Showing only $host",
                actionLabel = "Undo",
                showCheck = false,
                onAction = { viewModel.updateFilter(previous) },
            )
        },
    )

    // Back unwinds the list's own layers before it leaves the inspector: the search card, then a
    // connection scope. The handler registered last runs first.
    BackHandler(enabled = filterState.scopeId != null) { viewModel.leaveScope() }
    BackHandler(enabled = searchOpen) { viewModel.closeSearch() }

    LaunchedEffect(scopedId, scopedName, scopedProtocol) {
        if (scopedId != null) {
            scopeToConnection(ScopeTarget(scopedId, scopedName.orEmpty(), scopedProtocol))
            onScopeHandled()
        }
    }

    LaunchedEffect(mutedConnectionKey) {
        if (mutedConnectionKey != null) {
            // Muted from inside its own scope ("Show only this socket", then the socket screen):
            // the scope would now show nothing, so leave it, as a deleted connection's scope does.
            // Read the ViewModel's state, not the collected one: that lags a frame behind leaveScope(),
            // which restores the mutes set before the scope, and checking the stale copy would
            // announce a mute that already existed and let its Undo remove the user's own.
            if (mutedConnectionId != null && viewModel.filterState.value.scopeId == mutedConnectionId) viewModel.leaveScope()
            // Already muted — the connection screen cannot see the list's filter — is a no-op, not
            // a second chip or a snackbar announcing nothing.
            if (mutedConnectionKey !in viewModel.filterState.value.mutedConnections) muteConnection(mutedConnectionKey)
            onMuteHandled()
        }
    }

    LaunchedEffect(deletedId) {
        if (deletedId != null) {
            if (filterState.scopeId == deletedId) viewModel.leaveScope()
            onDeletedHandled()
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
                    ),
                    onExport = { viewModel.openSheet(ListSheet.Export) },
                    onClearAll = { viewModel.openSheet(ListSheet.ConfirmClearAll) },
                    paused = paused,
                    presetCount = allPresets.size,
                    onSavedPresets = { viewModel.openSheet(ListSheet.Presets) },
                    onTogglePause = { viewModel.togglePause() },
                    onMocks = onMocks.takeIf { viewModel.mockingEnabled },
                    mockCount = mocks.rules.size,
                    newestEntryId = viewModel.newestEntryId,
                )

                // 2p: capture stopped — the list is frozen until Resume.
                if (paused) {
                    PausedBanner(onResume = { viewModel.togglePause() })
                }

                // Said for as long as it is so: a mock forgotten here is a bug hunted elsewhere.
                if (mocks.inForce > 0) {
                    MocksBanner(mocks.inForce, onOpen = onMocks)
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
                        if (capturedKinds.isEmpty()) emptySet() else setOf(TransactionKind.GRAPHQL)
                    },
                    availableProtocols = capturedProtocols,
                    operationNames = operationNames,
                    labels = scopeLabels,
                    onLeaveScope = { viewModel.leaveScope() },
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (isEmpty && hasActiveQuery) {
                        // 2v (search found nothing) / 2w (filters match nothing)
                        NetstatNoResults(
                            query = searchText,
                            filterState = filterState,
                            onClearSearch = { viewModel.clearSearch() },
                            onClearFilters = {
                                viewModel.clearFilters()
                                snackbar.show("Filters cleared")
                            },
                            onShowMuted = { viewModel.clearMutes() },
                            omittedBodies = omittedBodies,
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().scrollEdge(listState),
                            // 88dp clears the search FAB; the system inset on top of it clears the
                            // navigation bar the feed now scrolls under.
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 6.dp,
                                bottom = 88.dp + systemBottomInset(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                // Every entry now lives in one table, so its id is unique across
                                // transactions and messages — no composite key needed.
                                count = pagingItems.itemCount,
                                // Peeks: the list asks for keys far past the screen, and reading a row loads its page.
                                key = pagingItems.itemKey { it.id },
                            ) { index ->
                                pagingItems[index]?.let { summary ->
                                    // 1h: a hit in a header or a body is invisible on the card, so
                                    // the row says where it was instead of looking like a misfire.
                                    val match = if (searchActive && !summary.isFrame) {
                                        produceState<SearchMatch?>(null, summary.id, searchText) {
                                            value = viewModel.matchFor(summary.id)
                                        }.value
                                    } else {
                                        null
                                    }
                                    // Both are kept while the row stays the same: every row stored reloads
                                    // the page, and with new ones each card on screen was drawn again.
                                    val onClick = remember(summary, onFrameClick, onConnectionClick, onTransactionClick) {
                                        {
                                            when {
                                                summary.isFrame -> onFrameClick(summary.id)
                                                summary.isConnection -> onConnectionClick(summary.id)
                                                else -> onTransactionClick(summary.id)
                                            }
                                        }
                                    }
                                    val actions = remember(summary, filterState) {
                                        // Inside a scope the chip row already filters by message
                                        // type, and the connection is the point of being there.
                                        if (filterState.isScoped()) {
                                            emptyList()
                                        } else {
                                            requestActions(summary, filterState, requestMenu) +
                                                rowActions(summary, filterState, scopeToConnection, muteConnection, muteMessage, muteName)
                                        }
                                    }
                                    TransactionListItem(
                                        summary = summary,
                                        onClick = onClick,
                                        searchQuery = searchText.ifBlank { null },
                                        match = match,
                                        scoped = filterState.isScoped(),
                                        actions = actions,
                                    )
                                }
                            }
                        }
                        ToTopPill(
                            // Results of a search are read, not watched.
                            visible = farFromTop && !followNewest && !searchOpen,
                            arrived = arrivedAbove,
                            onClick = {
                                followNewest = true
                                scope.launch { listState.scrollToItem(0) }
                            },
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
                        )
                    }
                }
            }

            // 1b: one search surface grows from a bottom-right FAB into the 1h / 1k card. It floats
            // over the list rather than shrinking it, so the results stay visible behind the card.
            if (!isEmptySetup) {
                NetstatSearchLayer(
                    expanded = searchOpen,
                    onExpand = { viewModel.openSearch() },
                    contentDescription = "Search requests",
                    modifier = Modifier.align(Alignment.BottomCenter).aboveSystemBottom(),
                ) { focusRequester ->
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
                        focusRequester = focusRequester,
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
            val capturedHosts by viewModel.capturedHosts.collectAsState()
            MoreFiltersSheet(
                filterState = draft,
                onFilterChanged = { viewModel.updateDraft(it) },
                resultCount = draftCount,
                capturedHosts = capturedHosts,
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
 * protocol it was narrowed to (3c), or the connection it was scoped to (3i/3k).
 */
@Composable
private fun listStat(
    filter: FilterState,
    stats: FeedStats,
    resultCount: Int?,
): ListStat = when {
    // 3i / 3k — one socket's frames.
    filter.scopeId != null || filter.isScoped() -> ListStat(
        count = resultCount ?: 0,
        noun = when (filter.frameDirection) {
            "sent" -> "sent"
            "received" -> "received"
            else -> ConnectionWords.of(filter.scopeProtocol).messages
        },
        trailing = filter.scopeName,
    )

    // 3c — the noun follows the filter: under GraphQL these are operations, and the count beside
    // them is bodies carrying `errors`, which is a different failure from an HTTP one.
    filter.isOnlyGraphQl -> ListStat(
        count = stats.operations,
        noun = if (stats.operations == 1) "operation" else "operations",
        secondaryCount = stats.operationErrors.takeIf { it > 0 },
        secondaryNoun = "with errors",
        secondaryTone = NetstatColors.Warning,
    )

    else -> requestStat(stats.total, stats.errors, stats.messages, NetstatColors.TextMuted)
}

/** What a request's long-press menu can do. */
private class RequestMenu(
    val copyUrl: (String) -> Unit,
    val copyCurl: (Long) -> Unit,
    val onlyHost: (String) -> Unit,
)

/**
 * The long-press menu of a request: the two things it is copied as, and its host on its own. Empty
 * for a connection and for messages, whose menu is [rowActions].
 */
private fun requestActions(summary: FeedRow, filter: FilterState, menu: RequestMenu): List<RowAction> {
    if (summary.isFrame || summary.isConnection) return emptyList()
    val url = summary.url ?: return emptyList()
    return buildList {
        add(RowAction("Copy URL", Icons.Default.ContentCopy) { menu.copyUrl(url) })
        add(RowAction("Copy as cURL", Icons.Default.Terminal) { menu.copyCurl(summary.id) })
        val host = summary.host?.takeIf { it.isNotBlank() && it != filter.host }
        // A search replaces the filters, so while there is one this would do nothing.
        if (host != null && filter.searchQuery.isNullOrBlank()) {
            add(RowAction("Show only this host", Icons.Default.Public) { menu.onlyHost(host) })
        }
    }
}

/**
 * The long-press menu of a message or the connection it belongs to: show only that
 * connection, hide its messages, hide this kind of message, hide what this message is about. Empty for a plain
 * request, which has nothing to mute — a request is never the noise.
 *
 * Only labels that name a kind are offered ([isMutableLabel]): hiding "text" would hide every
 * plain frame there is.
 */
private fun rowActions(
    summary: FeedRow,
    filter: FilterState,
    onScope: (ScopeTarget) -> Unit,
    onMuteConnection: (String) -> Unit,
    onMuteMessage: (String) -> Unit,
    onMuteName: (String) -> Unit,
): List<RowAction> {
    val connectionId = when {
        summary.isFrame -> summary.parentId
        summary.isConnection -> summary.id
        else -> null
    } ?: return emptyList()
    val thing = ConnectionWords.of(summary.protocol).thing
    val name = connectionName(summary)
    val key = connectionKey(summary.host, summary.path)
    return buildList {
        add(
            RowAction(
                label = "Show only this $thing",
                icon = Icons.Default.Link,
            ) { onScope(ScopeTarget(connectionId, name, summary.protocol)) }
        )
        if (key !in filter.mutedConnections) {
            add(
                RowAction("Hide this $thing's messages", Icons.Default.VisibilityOff) {
                    onMuteConnection(key)
                }
            )
        }
        val label = if (summary.isFrame) messageLabel(summary.label, summary.subtype) else null
        if (label != null && isMutableLabel(label) && label !in filter.mutedMessages) {
            add(
                RowAction("Hide “$label” messages", Icons.Default.VisibilityOff) { onMuteMessage(label) }
            )
        }
        // One subject, whatever kind its messages are: a single chatty subscription, a topic.
        val subject = summary.name?.takeIf { summary.isFrame && it.isNotBlank() }
        if (subject != null && subject !in filter.mutedNames) {
            val what = if (summary.kind == TransactionKind.GRAPHQL_WS) "operation “$subject”" else "“$subject”"
            add(RowAction("Hide $what", Icons.Default.VisibilityOff) { onMuteName(subject) })
        }
    }
}

private fun FilterState.isConstrained(): Boolean =
    kinds.isNotEmpty() || operationNames.isNotEmpty() ||
        methods.isNotEmpty() || statusCodeRange != null ||
        statusBuckets.isNotEmpty() ||
        includeTags.isNotEmpty() || excludeTags.isNotEmpty() ||
        searchQuery != null || isScoped() || hasMutes() || hasActiveAdvancedFilters()
