package aam.netstat.internal.ui.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import aam.netstat.internal.di.transactionListFactory
import aam.netstat.internal.ui.export.ExportSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionListScreen(
    onTransactionClick: (Long) -> Unit,
    onFrameClick: (Long) -> Unit = {},
    viewModel: TransactionListViewModel = viewModel(factory = transactionListFactory()),
) {
    val pagingItems = viewModel.transactions.collectAsLazyPagingItems()
    val filterState by viewModel.filterState.collectAsState()
    val allTags by viewModel.allTags.collectAsState(initial = emptyList())
    var isSearchVisible by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var showMoreFilters by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            if (isSearchVisible) {
                TopAppBar(
                    title = {
                        TextField(
                            value = searchText,
                            onValueChange = { text ->
                                searchText = text
                                viewModel.setSearchQuery(text.ifBlank { null })
                            },
                            placeholder = { Text("Search transactions...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            isSearchVisible = false
                            searchText = ""
                            viewModel.setSearchQuery(null)
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Close search")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("Netstat") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    actions = {
                        IconButton(onClick = { isSearchVisible = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { showExportSheet = true }) {
                            Icon(Icons.Default.Share, contentDescription = "Export")
                        }
                        IconButton(onClick = { viewModel.clearAll() }) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear all")
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            FilterChipBar(
                filterState = filterState,
                availableTags = allTags,
                onFilterChanged = { viewModel.updateFilter(it) },
                onMoreFilters = { showMoreFilters = true },
            )

            if (pagingItems.itemCount == 0 && pagingItems.loadState.refresh is LoadState.NotLoading) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (searchText.isNotBlank()) "No results for \"$searchText\""
                        else "No transactions captured yet.\n\nAdd the Netstat interceptor to your OkHttpClient to start capturing.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(32.dp),
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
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
                                    if (summary.isFrame && summary.frameId != null) {
                                        onFrameClick(summary.frameId)
                                    } else {
                                        onTransactionClick(summary.id)
                                    }
                                },
                                searchQuery = searchText.ifBlank { null },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMoreFilters) {
        MoreFiltersSheet(
            filterState = filterState,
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
