package aam.netstat.internal.ui.list

import aam.netstat.internal.data.SearchHistoryStore
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.export.curlFor
import aam.netstat.internal.data.db.FeedStats
import aam.netstat.internal.data.db.SearchMatch
import aam.netstat.internal.mock.MockState
import aam.netstat.internal.mock.MocksController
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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One persisted filter preset — its name and the filters it restores (2n). */
internal typealias SavedPreset = Pair<String, FilterState>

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
    private val mocksController: MocksController,
) : ViewModel() {

    val mockingEnabled: Boolean = mocksController.enabled
    val mocks: StateFlow<MockState> = mocksController.state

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

    /** The filter the rows on screen were last scrolled to the top for; outlives the composition. */
    private var positionedFor: FilterState? = null

    /** Emits when the list starts showing something else, and not on a rotation or a return to it. */
    val listChanged: Flow<FilterState> = settledFilter.filter { filter ->
        // Hiding a chatty connection from a row halfway down thins the same list out; stay there.
        val shown = filter.copy(mutedConnections = emptySet(), mutedMessages = emptySet(), mutedNames = emptySet())
        val changed = positionedFor != null && positionedFor != shown
        positionedFor = shown
        changed
    }

    // The jump threshold is for the way back to the top: from deep in the list it loads the first
    // page at once rather than every page in between.
    @OptIn(ExperimentalCoroutinesApi::class)
    val transactions = settledFilter.flatMapLatest { filter ->
        Pager(
            config = PagingConfig(pageSize = 30, prefetchDistance = 10, jumpThreshold = 90),
            pagingSourceFactory = { repository.getFilteredTransactionsPaged(filter) },
        ).flow
    }.cachedIn(viewModelScope)

    // These hold their last value too: collected cold, the chips and counts were gone for the first
    // frames of every return to the list.
    val allTags: StateFlow<List<String>> = repository.getAllTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Everything captured, regardless of filter — what the clear-all dialog is about to delete. */
    val transactionCount: StateFlow<Int> = repository.observeTransactionCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Rises with every row stored, whatever the filter hides — what the header's traffic bars count. */
    val newestEntryId = repository.observeNewestEntryId()

    /** The newest row stored when the reader scrolled away from the top; null while they are there. */
    private val leftTopAt = MutableStateFlow<Long?>(null)

    /** Rows that arrived above the list since it was scrolled away from its top, as far as the filter shows them. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val arrivedAbove: StateFlow<Int> = leftTopAt
        .flatMapLatest { id ->
            if (id == null) flowOf(0) else settledFilter.flatMapLatest { repository.observeCountAfter(id, it) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Told each time the list is composed too, so leaving the top twice in a row counts once. */
    fun followNewest(following: Boolean) {
        if (following) {
            leftTopAt.value = null
        } else if (leftTopAt.value == null) {
            viewModelScope.launch { leftTopAt.value = newestEntryId.first() }
        }
    }

    /**
     * Everything the header counts, re-measured whenever the filter changes so the numbers describe
     * the list on screen and not the whole capture (1b / 3c).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val feedStats: StateFlow<FeedStats> = settledFilter
        .flatMapLatest { repository.observeFeedStats(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FeedStats())

    /**
     * Which protocol chips exist. Unfiltered on purpose — a chip that disappeared because another
     * filter excluded its traffic could never be used to bring that traffic back.
     */
    val capturedKinds: StateFlow<List<String>> = repository.observeCapturedKinds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Connection protocols with a chip of their own (`WebSocket`, `MQTT`); unfiltered for the same reason. */
    val capturedProtocols: StateFlow<List<String>> = repository.observeCapturedProtocols()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Watched only while the filters sheet is open. */
    val capturedHosts: StateFlow<List<String>> = repository.observeCapturedHosts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Bodies too large to be searchable. Shown when a search finds nothing, so the answer reads
     * "nothing matched what we looked at" rather than "nothing matched".
     *
     * Watched only while a search is running: the count scans `entries` for oversized messages,
     * and Room re-runs it on every captured frame — paid all session long for a number that only
     * the search's empty state reads.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val omittedBodies: StateFlow<Int> = settledFilter
        .map { !it.searchQuery.isNullOrBlank() }
        .distinctUntilChanged()
        .flatMapLatest { searching -> if (searching) repository.observeOmittedBodies() else flowOf(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Options of 3c's "Operation ▾" menu. */
    val operationNames: StateFlow<List<String>> = repository.getOperationNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Options of the scoped label menu — 3k's graphql-ws message types. They are per-connection, so they follow the scope rather than being loaded once.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val scopeLabels: StateFlow<List<String>> = _filterState
        .map { it.scopeId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.getMessageLabels(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
            // Not `transactionCount`: a state flow drops an unchanged count, and a write that
            // completes a row changes the answers without changing how many rows there are.
            repository.observeTransactionCount().collect {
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

    /** The cURL command of one row's request, off the main thread and handed back on it. */
    fun curl(transactionId: Long, onReady: (String?) -> Unit) {
        viewModelScope.launch { onReady(repository.curlFor(transactionId)) }
    }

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

    /**
     * Every filter off, the search kept. Reads the filter as it is now — a caller holding the one it
     * rendered with would hand back a query the search field has since dropped.
     */
    fun clearFilters() {
        _filterState.value = FilterState(searchQuery = _filterState.value.searchQuery)
    }

    // --- Mutes ---
    //
    // Undo removes the one key it added, from the filter as it is by then, rather than restoring a
    // snapshot: between the tap and the Undo the user may have closed the search or changed a chip,
    // and a snapshot would quietly take those back too. A mute made before a scope lives in the
    // filter the scope will restore, so that copy is edited as well.

    fun muteConnection(key: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedConnections = it.mutedConnections + key) }
    }

    fun unmuteConnection(key: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedConnections = it.mutedConnections - key) }
        beforeScope = beforeScope?.let { it.copy(mutedConnections = it.mutedConnections - key) }
    }

    fun muteMessage(label: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedMessages = it.mutedMessages + label) }
    }

    fun unmuteMessage(label: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedMessages = it.mutedMessages - label) }
        beforeScope = beforeScope?.let { it.copy(mutedMessages = it.mutedMessages - label) }
    }

    fun muteName(name: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedNames = it.mutedNames + name) }
    }

    fun unmuteName(name: String) {
        _filterState.value = _filterState.value.let { it.copy(mutedNames = it.mutedNames - name) }
        beforeScope = beforeScope?.let { it.copy(mutedNames = it.mutedNames - name) }
    }

    /** Brings every muted message back — the search's empty state offers it, since mutes outlive a search. */
    fun clearMutes() {
        _filterState.value = _filterState.value.copy(
            mutedConnections = emptySet(),
            mutedMessages = emptySet(),
            mutedNames = emptySet(),
        )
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
     * Scopes the list to one connection's entries — a WebSocket's frames (3i/3k), an
     * MQTT session's messages.
     */
    fun scopeToConnection(target: ScopeTarget) {
        if (_filterState.value.scopeId == null) beforeScope = _filterState.value
        _filterState.value = FilterState(
            scopeId = target.id,
            scopeName = target.name,
            scopeProtocol = target.protocol,
            // The search card stays open across a scope, so its query has to stay with it: a scope
            // reached from a search result is a search inside that connection.
            searchQuery = _filterState.value.searchQuery,
        )
    }

    /** The filter a scope replaced, which Back returns to. Null once the scope has been left. */
    private var beforeScope: FilterState? = null

    /**
     * Back out of a connection scope. The list is the root destination, so without this the system
     * Back would close the inspector from inside what reads as a sub-screen.
     */
    fun leaveScope() {
        // The query is the search field's, not the one saved with the filter: the search may have
        // been closed inside the scope, and restoring it would filter by text no longer on screen.
        _filterState.value = (beforeScope ?: FilterState()).copy(searchQuery = _searchText.value.ifBlank { null })
        beforeScope = null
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

    /** The rules stay, and the switch on their screen turns them on again. */
    fun turnOffMocks() = mocksController.setActive(false)

    /** Flips capture on/off and re-posts the notification so its action flips too (2p / 2o). */
    fun togglePause() {
        captureControl.toggle()
        notificationManager.refresh()
    }

    fun clearAll() {
        viewModelScope.launch {
            repository.clearAll()
            notificationManager.onCleared()
        }
    }
}
