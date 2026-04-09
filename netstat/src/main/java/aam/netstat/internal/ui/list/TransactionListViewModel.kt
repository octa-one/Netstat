package aam.netstat.internal.ui.list

import aam.netstat.internal.data.TransactionRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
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

    fun updateFilter(newFilter: FilterState) {
        _filterState.value = newFilter
    }

    fun setSearchQuery(query: String?) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    fun clearAll() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }
}
