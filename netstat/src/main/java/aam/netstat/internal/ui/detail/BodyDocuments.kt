package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.detail.json.JsonDocumentState
import aam.netstat.internal.ui.detail.renderers.DecodedImage
import aam.netstat.internal.ui.detail.renderers.FormFields
import aam.netstat.internal.ui.detail.renderers.GraphQlDocument
import aam.netstat.internal.ui.detail.renderers.XmlLines
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * What the decoded views made of one body, each parsed off the main thread when its view is first
 * shown, and the search over the one on screen. It lives in the screen's ViewModel beside
 * [BodyViewState], so neither a rotation nor a switch of views parses anything again.
 */
internal class BodyDocuments(scope: CoroutineScope) {
    val json = JsonDocumentState(scope)
    val xml = Decoded<XmlLines>(scope)
    val graphQl = Decoded<GraphQlDocument>(scope)
    val form = Decoded<FormFields>(scope)
    val image = Decoded<DecodedImage>(scope)
    val search = DocumentSearch(scope)
}

/** One decoded form of a body; null until it is ready. */
internal class Decoded<T : Any>(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    var value by mutableStateOf<T?>(null)
        private set

    private var source: Any? = null
    private var job: Job? = null

    /** Decodes [source] unless that is what this already holds. A byte array is compared by identity. */
    fun load(source: Any, decode: () -> T) {
        if (this.source == source) return
        this.source = source
        job?.cancel()
        value = null
        job = scope.launch { value = withContext(worker) { decode() } }
    }
}

/** Where a search hit: per occurrence, in order, the list item it is on. */
internal class DocumentHits(val items: IntArray) {
    companion object {
        val NONE = DocumentHits(IntArray(0))
    }
}

/**
 * The search over a document held in memory, the counterpart of [BodyViewState.searchFile].
 *
 * A result belongs to the document, query and options it was asked with, and [hitsFor] gives it out
 * for nothing else: after a fold or a switch of views the query is the same, but the item numbers
 * point at other lines.
 */
internal class DocumentSearch(
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private class Question(val document: Any, val query: String?, val options: BodySearchOptions) {
        fun isSame(other: Question?): Boolean = other != null &&
            document === other.document && query == other.query && options == other.options
    }

    private var answer by mutableStateOf<Pair<Question, DocumentHits>?>(null)
    private var asked: Question? = null
    private var job: Job? = null

    /** The hits, or null while they are being looked for. */
    fun hitsFor(document: Any, query: String?, options: BodySearchOptions): DocumentHits? =
        answer?.takeIf { (question, _) -> question.isSame(Question(document, query, options)) }?.second

    /** Runs [find] unless this was just asked; it is handed the function that finds the query in a text. */
    fun search(
        document: Any,
        query: String?,
        options: BodySearchOptions,
        find: suspend (rangesIn: (String) -> List<IntRange>) -> DocumentHits,
    ) {
        val question = Question(document, query, options)
        val previous = asked
        if (question.isSame(previous)) return
        asked = question
        job?.cancel()
        if (query.isNullOrBlank()) {
            answer = question to DocumentHits.NONE
            return
        }
        // Only typing is waited out: a fold or another view is a single step.
        val typing = previous?.document === document
        job = scope.launch {
            val hits = withContext(worker) {
                if (typing) delay(SEARCH_DEBOUNCE_MS.milliseconds)
                find(rangeFinder(query, options))
            }
            answer = question to hits
        }
    }
}

/** Hits over [count] items, [occurrences] saying how many there are on one of them. */
internal suspend fun hitsByItem(count: Int, occurrences: (Int) -> Int): DocumentHits {
    val items = ArrayList<Int>()
    for (i in 0 until count) {
        if (i % 1_000 == 0) currentCoroutineContext().ensureActive()
        repeat(occurrences(i)) { items += i }
    }
    return DocumentHits(items.toIntArray())
}

/**
 * Searches the [document] on screen, reports the count to [state] and keeps [listState] on the
 * current match. Null while looking: nothing is reported then, since a passing zero would lose the
 * reader's place among the matches.
 */
@Composable
internal fun DocumentSearch.hitsOnScreen(
    document: Any,
    state: BodyViewState,
    listState: LazyListState,
    find: suspend (rangesIn: (String) -> List<IntRange>) -> DocumentHits,
): DocumentHits? {
    val query = state.activeQuery
    val options = state.options
    LaunchedEffect(document, query, options) { search(document, query, options, find) }

    val hits = hitsFor(document, query, options)
    LaunchedEffect(hits) { if (hits != null) state.reportMatches(hits.items.size) }
    LaunchedEffect(hits, state.currentMatchIndex) {
        val item = hits?.items?.getOrNull(state.currentMatchIndex) ?: return@LaunchedEffect
        listState.animateScrollToItem(item)
    }
    return hits
}

/** Composition-scoped [BodyDocuments] for `@Preview`s and plain renderers — see [rememberBodyViewState]. */
@Composable
internal fun rememberBodyDocuments(): BodyDocuments {
    val scope = rememberCoroutineScope()
    return remember { BodyDocuments(scope) }
}
