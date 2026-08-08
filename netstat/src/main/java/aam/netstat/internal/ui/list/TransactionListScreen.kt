package aam.netstat.internal.ui.list

import aam.netstat.internal.di.transactionListFactory
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems

@Composable
internal fun TransactionListScreen(
    onTransactionClick: (Long) -> Unit,
    onWebSocketClick: (Long) -> Unit = {},
    onFrameClick: (Long) -> Unit = {},
    viewModel: TransactionListViewModel = viewModel(factory = transactionListFactory()),
) {
    val pagingItems = viewModel.transactions.collectAsLazyPagingItems()
    val filterState by viewModel.filterState.collectAsState()
    val allTags by viewModel.allTags.collectAsState(initial = emptyList())
    val requestCount by viewModel.transactionCount.collectAsState(initial = 0)
    val errorCount by viewModel.errorCount.collectAsState(initial = 0)
    val resultCount by viewModel.resultCount.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    var searchText by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var showMoreFilters by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    val isEmpty = pagingItems.itemCount == 0 &&
        pagingItems.loadState.refresh is LoadState.NotLoading
    val hasActiveQuery = searchText.isNotBlank() || filterState.isConstrained()
    val isEmptySetup = isEmpty && !hasActiveQuery

    Scaffold(containerColor = NetstatColors.Screen) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (isEmptySetup) {
                // 1i: bare "Netstat" wordmark, no stat header / filter chips / search bar.
                Text(
                    "Netstat",
                    style = NetstatType.Wordmark,
                    modifier = Modifier.padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 6.dp),
                )
                NetstatEmptyState(modifier = Modifier.weight(1f).fillMaxWidth())
                return@Column
            }

            ListStatHeader(
                requestCount = requestCount,
                errorCount = errorCount,
                onExport = { showExportSheet = true },
                onClearAll = { viewModel.clearAll() },
            )

            FilterChipBar(
                filterState = filterState,
                availableTags = allTags,
                onFilterChanged = { viewModel.updateFilter(it) },
                onMoreFilters = { showMoreFilters = true },
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    isEmpty && hasActiveQuery -> NetstatNoResults(query = searchText)
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            count = pagingItems.itemCount,
                            key = { index ->
                                val item = pagingItems[index]
                                if (item?.frameId != null) "frame_${item.frameId}"
                                else item?.id ?: index
                            },
                        ) { index ->
                            pagingItems[index]?.let { summary ->
                                TransactionListItem(
                                    summary = summary,
                                    onClick = {
                                        when {
                                            summary.isFrame && summary.frameId != null -> onFrameClick(summary.frameId)
                                            summary.isWebSocket -> onWebSocketClick(summary.id)
                                            else -> onTransactionClick(summary.id)
                                        }
                                    },
                                    searchQuery = searchText.ifBlank { null },
                                )
                            }
                        }
                    }
                }
            }

            // 1k: recents + saved filters strip, shown above the bar while focused & empty.
            if (searchFocused && searchText.isBlank()) {
                val presets = remember(searchFocused) { viewModel.savedPresets() }
                NetstatSearchSuggestions(
                    recents = recentSearches,
                    presets = presets,
                    onPickRecent = { q ->
                        searchText = q
                        viewModel.setSearchQuery(q)
                        viewModel.recordSearch(q)
                    },
                    onApplyPreset = { preset -> viewModel.updateFilter(preset.copy(searchQuery = filterState.searchQuery)) },
                )
            }

            // Persistent bottom search bar (1b collapsed / 1h active / 1k overlay).
            BottomSearchBar(
                query = searchText,
                resultCount = resultCount,
                onQueryChange = { text ->
                    searchText = text
                    viewModel.setSearchQuery(text.ifBlank { null })
                },
                onSubmit = { text -> if (text.isNotBlank()) viewModel.recordSearch(text) },
                onClear = {
                    searchText = ""
                    viewModel.setSearchQuery(null)
                },
                onFocusChanged = { searchFocused = it },
            )
        }
    }

    if (showMoreFilters) {
        MoreFiltersSheet(
            filterState = filterState,
            resultCountFor = { viewModel.countFor(it) },
            onApply = { newFilter ->
                viewModel.updateFilter(newFilter)
                showMoreFilters = false
            },
            onDismiss = { showMoreFilters = false },
        )
    }

    if (showExportSheet) {
        ExportSheet(
            filterState = filterState,
            onDismiss = { showExportSheet = false },
        )
    }
}

private fun FilterState.isConstrained(): Boolean =
    protocol != null || method != null || statusCodeRange != null ||
        statusBuckets.isNotEmpty() ||
        hasError == true || includeTags.isNotEmpty() || excludeTags.isNotEmpty() ||
        searchQuery != null || hasActiveAdvancedFilters()
