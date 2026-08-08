package aam.netstat.internal.ui.list

import aam.netstat.api.Netstat
import aam.netstat.internal.data.SearchHistoryStore
import aam.netstat.internal.data.TransactionRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class TransactionListViewModel @Inject constructor(
    private val repository: TransactionRepository,
) : ViewModel() {

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState

    @OptIn(ExperimentalCoroutinesApi::class)
    val transactions = _filterState.flatMapLatest { filter ->
        Pager(
            config = PagingConfig(pageSize = 30, prefetchDistance = 10),
            pagingSourceFactory = { repository.getFilteredTransactionsPaged(filter) },
        ).flow
    }.cachedIn(viewModelScope)

    val allTags = repository.getAllTags()

    /** Total captured transactions, for the list stat header. */
    val transactionCount = repository.observeTransactionCount()

    /** Failed + 4xx/5xx transactions, for the list stat header. */
    val errorCount = repository.observeErrorCount()

    /** Live count of rows matching the active filter/search — the "N results" affordances. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val resultCount: StateFlow<Int?> = _filterState
        .mapLatest { repository.countMatching(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Recent free-text searches for the search overlay's suggestions strip (1k). */
    private val _recentSearches = MutableStateFlow(SearchHistoryStore.recent())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    private val filterPresets = FilterPresets(Netstat.appContext)

    /** Persisted saved filters for the search overlay's suggestions strip (1k). */
    fun savedPresets(): List<Pair<String, FilterState>> =
        filterPresets.getNames().mapNotNull { name -> filterPresets.load(name)?.let { name to it } }

    /** Count of rows matching a draft filter (for the filters sheet's "Show N results" CTA). */
    suspend fun countFor(filter: FilterState): Int = repository.countMatching(filter)

    fun updateFilter(newFilter: FilterState) {
        _filterState.value = newFilter
    }

    fun setSearchQuery(query: String?) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    /** Records a submitted query into the recents strip. */
    fun recordSearch(query: String) {
        SearchHistoryStore.record(query)
        _recentSearches.value = SearchHistoryStore.recent()
    }

    fun clearAll() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }
}
