package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.util.textsearch.FileTextSearcher
import androidx.collection.IntList
import androidx.collection.LongList
import androidx.collection.MutableIntList
import androidx.collection.MutableLongList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/** Cap resolved matches — navigating past a few thousand hits is impractical anyway. */
private const val MATCH_CAP = 5_000

/** How long the query has to settle before the body is searched again. */
internal const val SEARCH_DEBOUNCE_MS = 120L

/**
 * Matches over a body file in the file's **byte-offset space** — the single coordinate system the
 * text-search engine speaks, and the one thing about a search that no layout can change.
 *
 * Deliberately holds no row numbers: which display row an offset falls on depends on the viewport
 * width, so the rows are projected by the viewer while the offsets — the expensive part, a full
 * pass over the file — are computed once and outlive the composition that asked for them.
 */
internal class ByteMatches(val offsets: LongList, val lengths: IntList) {
    val total: Int get() = offsets.size

    companion object {
        val EMPTY = ByteMatches(MutableLongList(), MutableIntList())
    }
}

/**
 * Everything a body card remembers about how its body is being looked at, plus the results of the
 * work those questions cost: the selected view, whether lines wrap, the search query and the user's
 * place in its matches, and — for the file-backed viewer — the byte-offset scan and the row index.
 *
 * It lives in a ViewModel rather than in the composition because every field is one of two things:
 * an answer the user gave, which a rotation must not silently discard, or a full pass over the body
 * file, which a rotation must not silently redo. On a 10 MB payload the second kind is seconds of
 * work and the first is the user's place in 4,000 matches.
 *
 * What stays in the composition is what depends on the viewport and is cheap to redo there:
 * projecting [fileMatches] onto display rows, and reading the rows currently on screen.
 */
internal class BodyViewState(private val scope: CoroutineScope) {

    /** Selected view pill (JSON / Raw / Hex / …). Null until the views for a body are resolved. */
    var selectedLabel by mutableStateOf<String?>(null)
        private set

    /** Every chunk with a wrap button (1e/1f/2e/2f) starts in the active accent state. */
    var wrapLines by mutableStateOf(true)
        private set

    var headersExpanded by mutableStateOf(false)
        private set

    /** Whether the floating search card (3d/3e) is up, in place of the search FAB. */
    var searchOpen by mutableStateOf(false)
        private set

    var query by mutableStateOf("")
        private set

    var options by mutableStateOf(BodySearchOptions())
        private set

    /** Total occurrences reported by whichever viewer is drawing — the "17" of "3/17". */
    var matchCount by mutableIntStateOf(0)
        private set

    /** Which occurrence the viewer is parked on — the "3" of "3/17". */
    var currentMatchIndex by mutableIntStateOf(0)
        private set

    /** The query the viewers act on: an empty field means no search, not a search for "". */
    val activeQuery: String? get() = query.ifEmpty { null }

    /** Whether [selectedLabel] is the user's answer; until it is, the card follows the body's first view. */
    private var viewPicked = false

    fun selectView(label: String) {
        viewPicked = true
        if (label == selectedLabel) return
        selectedLabel = label
        // A different view is a different body: its matches are not this view's matches.
        currentMatchIndex = 0
    }

    /** Points the card at [label] unless the user already picked a view for this body. */
    fun defaultView(label: String?) {
        // Not only when nothing is selected: a response still in progress has no type yet and offers
        // Raw first, and its image or JSON would then stay on Raw once it arrived.
        if (viewPicked || label == selectedLabel) return
        selectedLabel = label
        currentMatchIndex = 0
    }

    /** Drops a selection the current body has no view for (a new payload, a fallback to Text). */
    fun reconcileView(labels: List<String>) {
        if (selectedLabel != null && selectedLabel !in labels) {
            selectedLabel = labels.firstOrNull()
            currentMatchIndex = 0
        }
    }

    fun toggleWrap() {
        wrapLines = !wrapLines
    }

    fun toggleHeaders() {
        headersExpanded = !headersExpanded
    }

    fun openSearch() {
        searchOpen = true
    }

    /** Closing the card ends the search — the highlights go with the bar that explained them. */
    fun closeSearch() {
        searchOpen = false
        updateQuery("")
    }

    fun updateQuery(text: String) {
        if (text == query) return
        query = text
        currentMatchIndex = 0
    }

    fun updateOptions(newOptions: BodySearchOptions) {
        if (newOptions == options) return
        options = newOptions
        currentMatchIndex = 0
    }

    /**
     * Records how many occurrences the active viewer found. A count that shrank under the cursor
     * sends it back to the first hit rather than leaving "8/3" on screen.
     */
    fun reportMatches(count: Int) {
        matchCount = count
        if (currentMatchIndex >= count) currentMatchIndex = 0
    }

    fun nextMatch() {
        if (matchCount > 0) currentMatchIndex = (currentMatchIndex + 1) % matchCount
    }

    fun previousMatch() {
        if (matchCount > 0) currentMatchIndex = (currentMatchIndex - 1).mod(matchCount)
    }

    // --- File-backed viewer: the two whole-file passes, kept off the composition ---

    /** Byte offsets of the active query in the body file, or [ByteMatches.EMPTY] while idle. */
    var fileMatches by mutableStateOf(ByteMatches.EMPTY)
        private set

    /** Display-row index of the body file for the wrap width the viewer last asked for. */
    var wrapIndex by mutableStateOf<WrapIndex?>(null)
        private set

    private var searchKey: Any? = null
    private var searchJob: Job? = null
    private var indexKey: Pair<String, Int>? = null
    private var indexJob: Job? = null

    private var searcher: FileTextSearcher? = null
    private var searcherPath: String? = null

    /**
     * Scans [file] for the active query. Idempotent for a given (file, query, options): a rotation
     * re-runs the effect that calls this and the already-finished — or still-running — scan is kept
     * instead of started over.
     */
    fun searchFile(file: File) {
        val key = listOf(file.absolutePath, query, options)
        if (key == searchKey) return
        searchKey = key
        searchJob?.cancel()
        val text = activeQuery
        if (text == null) {
            fileMatches = ByteMatches.EMPTY
            return
        }
        searchJob = scope.launch {
            val result = withContext(Dispatchers.Default) {
                // The leading delay debounces: a keystroke arriving now cancels this job before it
                // has read a byte.
                delay(SEARCH_DEBOUNCE_MS.milliseconds)
                val offsets = MutableLongList()
                val lengths = MutableIntList()
                // Plain search runs the byte-pattern scanner (fixed needle length); regex runs the
                // segment matcher. Both speak the same byte-offset space.
                val flow = if (options.regex) {
                    options.compile(text)?.let { regexMatches(file, it, MATCH_CAP) }
                } else {
                    val needleBytes = text.toByteArray(Charsets.UTF_8).size
                    searcherFor(file).search(text, ignoreCase = !options.caseSensitive)
                        .map { ByteMatch(it, needleBytes) }
                }
                flow?.takeWhile { offsets.size < MATCH_CAP }?.collect { match ->
                    offsets.add(match.offset)
                    lengths.add(match.byteLength)
                }
                ByteMatches(offsets, lengths)
            }
            fileMatches = result
        }
    }

    /**
     * Builds the display-row index of [file] at [wrapCols]. Also idempotent per key — and in
     * regular (horizontal-scroll) mode `wrapCols` is `Int.MAX_VALUE` regardless of the viewport, so
     * a rotation does not rebuild it at all.
     */
    fun indexFile(file: File, wrapCols: Int) {
        val key = file.absolutePath to wrapCols
        if (key == indexKey) return
        indexKey = key
        indexJob?.cancel()
        wrapIndex = null
        indexJob = scope.launch {
            wrapIndex = withContext(Dispatchers.Default) { WrapIndex.build(file, wrapCols) }
        }
    }

    /** One searcher per file — it opens (and for large files maps) the file in its constructor. */
    private fun searcherFor(file: File): FileTextSearcher {
        val path = file.absolutePath
        val existing = searcher
        if (existing != null && searcherPath == path) return existing
        existing?.close()
        return FileTextSearcher(file).also {
            searcher = it
            searcherPath = path
        }
    }

    /** Releases the mapped/open body file. Call from the owning ViewModel's `onCleared`. */
    fun close() {
        searchJob?.cancel()
        indexJob?.cancel()
        searcher?.close()
        searcher = null
        searcherPath = null
    }
}

/**
 * A [BodyViewState] tied to the composition instead of a ViewModel — for `@Preview`s and for the
 * public [aam.netstat.api.BodyRenderer] entry point, which is handed a [RenderParams] and has
 * nowhere to keep anything. A screen must not use this: surviving the composition is the whole
 * reason the class exists.
 *
 * When [params] is given it is the source of truth for wrap and query, since the caller owns them.
 */
@Composable
internal fun rememberBodyViewState(params: RenderParams? = null): BodyViewState {
    val scope = rememberCoroutineScope()
    val state = remember { BodyViewState(scope) }
    if (params != null) {
        LaunchedEffect(params.lineBreak, params.searchQuery) {
            if (state.wrapLines != params.lineBreak) state.toggleWrap()
            state.updateQuery(params.searchQuery.orEmpty())
        }
    }
    return state
}
