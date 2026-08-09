package aam.netstat.internal.ui.list

import aam.netstat.internal.data.SearchHistoryStore
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.FeedStats
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.notification.CaptureControl
import aam.netstat.internal.notification.NetstatNotificationManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One persisted filter preset — its name and the filters it restores (2n). */
internal typealias SavedPreset = Pair<String, FilterState>

/** The stream the list is scoped to, as design 3L's header and footer need it. */
internal data class StreamScope(
    val requestLine: String,
    val statusCode: Int?,
    val openedAt: Long,
    val closedAt: Long?,
    val eventCount: Int,
) {
    val isOpen: Boolean get() = closedAt == null
}

/** How long the search field has to settle before the list re-queries. */
private const val SEARCH_DEBOUNCE_MS = 250L

/**
 * Bound on the per-row lookup caches. Well past a screenful, so scrolling back never re-queries,
 * and small enough that a long capture cannot grow them without limit.
 */
private const val ROW_CACHE_LIMIT = 256

/**
 * The one thing open over the list. Sheets and the clear-all confirmation share a slot on purpose:
 * they are all modal, and two of them at once is a stack the back gesture unwinds one surprise at
 * a time. Held by the ViewModel so a rotation does not close what the user opened.
 */
internal sealed interface ListSheet {
    data object MoreFilters : ListSheet
    data object Export : ListSheet
    data object Presets : ListSheet
    data class SharePreset(val preset: SavedPreset) : ListSheet
    data object ImportPreset : ListSheet
    data object ConfirmClearAll : ListSheet
}

internal class TransactionListViewModel @Inject constructor(
    private val repository: TransactionRepository,
    private val presetsController: PresetsController,
    private val searchHistory: SearchHistoryStore,
    private val captureControl: CaptureControl,
    private val notificationManager: NetstatNotificationManager,
) : ViewModel() {

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState

    /**
     * What is typed in the search field.
     *
     * Distinct from [FilterState.searchQuery] on purpose — that one is debounced before it reaches
     * a query, this one has to follow every keystroke — but owned here rather than by the field, so
     * that after a rotation the text and the filtered list still agree. They used to part ways: the
     * filter survived in this ViewModel while the field came back empty over a filtered list.
     */
    private val _searchText = MutableStateFlow("")
    val searchText: StateFlow<String> = _searchText

    /** Whether the search card (1h/1k) is open in place of the FAB. */
    private val _searchOpen = MutableStateFlow(false)
    val searchOpen: StateFlow<Boolean> = _searchOpen

    private val _sheet = MutableStateFlow<ListSheet?>(null)
    val sheet: StateFlow<ListSheet?> = _sheet

    /**
     * The filter every query reads, with typing settled first.
     *
     * The chips change one tap at a time and should act at once; free text arrives a character at a
     * time and each one used to re-run the search across every stored preview. Only the typing is
     * held back, and only while it is still changing.
     */
    @OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    private val settledFilter: Flow<FilterState> = _filterState
        .debounce { if (it.searchQuery.isNullOrBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val transactions = settledFilter.flatMapLatest { filter ->
        Pager(
            config = PagingConfig(pageSize = 30, prefetchDistance = 10),
            pagingSourceFactory = { repository.getFilteredTransactionsPaged(filter) },
        ).flow
    }.cachedIn(viewModelScope)

    val allTags = repository.getAllTags()

    /** Everything captured, regardless of filter — what the clear-all dialog is about to delete. */
    val transactionCount = repository.observeTransactionCount()

    /**
     * Everything the header counts, re-measured whenever the filter changes so the numbers describe
     * the list on screen and not the whole capture (1b / 3c / 3j).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val feedStats: StateFlow<FeedStats> = settledFilter
        .flatMapLatest { repository.observeFeedStats(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FeedStats())

    /**
     * Which protocol chips exist. Unfiltered on purpose — a chip that disappeared because another
     * filter excluded its traffic could never be used to bring that traffic back.
     */
    val capturedKinds = repository.observeCapturedKinds()

    /**
     * Bodies too large to be searchable. Shown when a search finds nothing, so the answer reads
     * "nothing matched what we looked at" rather than "nothing matched".
     */
    val omittedBodies = repository.observeOmittedBodies()

    /** Options of 3c's "Operation ▾" menu. */
    val operationNames = repository.getOperationNames()

    /**
     * Options of the scoped menus — 3k's graphql-ws message types and 3L's `event:` names. Both are
     * per-connection, so they follow the scope rather than being loaded once.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val scopeMessageTypes: StateFlow<List<String>> = _filterState
        .flatMapLatest { filter ->
            val id = filter.scopeId
            if (id == null || filter.scopeIsStream) flowOf(emptyList())
            else repository.getSocketMessageTypes(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val scopeEventNames: StateFlow<List<String>> = _filterState
        .flatMapLatest { filter ->
            val id = filter.scopeId
            if (id == null || !filter.scopeIsStream) flowOf(emptyList()) else repository.getStreamEventNames(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The stream the list is scoped to (3L): its header line and the "Stream opened" footer that
     * closes the event list. Null whenever the scope is not a stream.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val scopedStream: StateFlow<StreamScope?> = _filterState
        .flatMapLatest { filter ->
            val id = filter.scopeId
            if (id == null || !filter.scopeIsStream) {
                flowOf(null)
            } else {
                repository.getTransactionDetail(id).map { detail ->
                    detail?.let {
                        StreamScope(
                            requestLine = listOfNotNull(it.request?.method, it.request?.path)
                                .joinToString(" "),
                            statusCode = it.response?.statusCode,
                            openedAt = it.transaction.timestamp,
                            closedAt = it.transaction.closedAt,
                            eventCount = it.transaction.eventCount ?: 0,
                        )
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Live count of rows matching the active filter/search — the "N results" affordances. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val resultCount: StateFlow<Int?> = settledFilter
        .mapLatest { repository.countMatching(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Live capture on/off state (2p), shared with the notification's Pause action (2o). */
    val paused: StateFlow<Boolean> = captureControl.paused

    /** Past free-text searches, for the strip the search card shows while focused and empty (1k). */
    private val _recentSearches = MutableStateFlow(searchHistory.recent())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    // --- Presets (2n), whose rules live in PresetsController ---

    /** Persisted saved filters — the 2n sheet (the search card is free text only). */
    val presets: StateFlow<List<SavedPreset>> = presetsController.saved

    /** The app's own presets, minus any a saved preset has taken the name of. */
    val builtInPresets: StateFlow<List<SavedPreset>> = presetsController.builtIn

    /** Every name spoken for right now — what a new preset may not be called. */
    fun takenNames(): Set<String> = presetsController.takenNames()

    /**
     * Saves [filter] under [name], defaulting to the active filters (2n). The free-text query is
     * always dropped: a preset is a lens on the capture, and "everything containing user_42" is a
     * question about one session rather than a lens worth keeping.
     */
    fun savePreset(name: String, filter: FilterState = _filterState.value) {
        presetsController.save(name, filter.copy(searchQuery = null))
    }

    fun deletePreset(name: String) = presetsController.delete(name)

    /** Puts a deleted preset back under its original name and filters — the 2n Undo. */
    fun restorePreset(preset: SavedPreset) = presetsController.restore(preset)

    /**
     * Answers to questions about rows the list is showing, kept between compositions.
     *
     * Every one of these is a database round trip fired from inside a `produceState` — per chip in
     * the filter bar, per preset in the sheet, per visible row of the feed. Scrolling away and back
     * used to re-ask, and so did every rotation. They are cleared whenever the capture changes, so
     * what they hold is never staler than the feed itself, which is the only reason a cache is
     * allowed here at all.
     *
     * Access is confined to the main dispatcher — `viewModelScope` and the composition's scope are
     * both `Dispatchers.Main`, and the suspension points are inside the repository — so these are
     * plain maps.
     */
    private val countCache = LinkedHashMap<FilterState, Int>()
    private val matchCache = LinkedHashMap<Pair<Long, String>, SearchMatch?>()

    init {
        viewModelScope.launch {
            // Anything captured, deleted or cleared can change either of these answers.
            transactionCount.collect {
                countCache.clear()
                matchCache.clear()
            }
        }
    }

    /** Stores [value] and returns it, dropping the oldest entry once [limit] is reached. */
    private fun <K, V> LinkedHashMap<K, V>.remember(key: K, value: V, limit: Int = ROW_CACHE_LIMIT): V {
        if (size >= limit) remove(keys.first())
        this[key] = value
        return value
    }

    /** Count of rows matching a draft filter (for the filters sheet's "Show N results" CTA). */
    suspend fun countFor(filter: FilterState): Int =
        countCache[filter] ?: countCache.remember(filter, repository.countMatching(filter))

    /** Why a search result matched, when the card does not already show it (1h). */
    suspend fun matchFor(transactionId: Long): SearchMatch? {
        val query = _filterState.value.searchQuery ?: return null
        val key = transactionId to query
        if (key in matchCache) return matchCache[key]
        return matchCache.remember(key, repository.searchMatch(transactionId, query))
    }

    fun updateFilter(newFilter: FilterState) {
        _filterState.value = newFilter
    }

    fun setSearchQuery(query: String?) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    // --- Search field and the surfaces over the list ---

    /** One edit of the search field: the text the user sees and the query the list runs. */
    fun onSearchTextChange(text: String) {
        _searchText.value = text
        setSearchQuery(text.ifBlank { null })
    }

    fun openSearch() {
        _searchOpen.value = true
    }

    /** Closing the card also ends the search — the results it produced were its explanation. */
    fun closeSearch() {
        _searchOpen.value = false
        clearSearch()
    }

    fun clearSearch() {
        _searchText.value = ""
        setSearchQuery(null)
    }

    fun openSheet(sheet: ListSheet) {
        // The filters sheet edits a copy, so it starts from whatever is on screen right now.
        if (sheet is ListSheet.MoreFilters) _draftFilter.value = _filterState.value
        _sheet.value = sheet
    }

    fun closeSheet() {
        _sheet.value = null
    }

    // --- The filters sheet's draft (1g) ---

    /**
     * The filters being edited in the sheet, which are not the filters the list is running: the
     * sheet applies on its CTA, so until then this is a proposal. It lives here so a rotation with
     * the sheet open does not throw away a half-built filter.
     */
    private val _draftFilter = MutableStateFlow(FilterState())
    val draftFilter: StateFlow<FilterState> = _draftFilter

    fun updateDraft(filter: FilterState) {
        _draftFilter.value = filter
    }

    /** What the sheet's "Show N results" button promises, for the draft as it currently stands. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val draftCount: StateFlow<Int?> = _draftFilter
        .mapLatest { countFor(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Scopes the list to one connection's entries — a WebSocket's frames (3i/3k) or a stream's
     * events (3L). The caller knows which it is; the flag decides both the chip prefix and which
     * table the rows come from.
     */
    fun scopeToConnection(transactionId: Long, name: String, isStream: Boolean = false) {
        _filterState.value = FilterState(
            scopeId = transactionId,
            scopeName = name,
            scopeIsStream = isStream,
        )
    }

    /** Records a submitted query into the recents strip. */
    fun recordSearch(query: String) {
        searchHistory.record(query)
        _recentSearches.value = searchHistory.recent()
    }

    /** Drops every past search (the strip's "Clear history" pill). The active query is untouched. */
    fun clearSearchHistory() {
        searchHistory.clear()
        _recentSearches.value = emptyList()
    }

    /** Flips capture on/off and re-posts the notification so its action flips too (2p / 2o). */
    fun togglePause() {
        captureControl.toggle()
        notificationManager.refresh()
    }

    fun clearAll() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }
}
