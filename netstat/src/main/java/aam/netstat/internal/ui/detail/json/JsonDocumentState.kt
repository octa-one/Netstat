package aam.netstat.internal.ui.detail.json

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What parsing a body as JSON produced. */
internal sealed interface JsonParseResult {
    data object Loading : JsonParseResult
    /** Not JSON, or JSON that was cut. */
    data object Failed : JsonParseResult
    /** One value, or several in a row (NDJSON). */
    data class Success(val nodes: List<JsonNode>) : JsonParseResult
}

/**
 * The parsed JSON document behind the tree view, and which of its nodes are folded.
 *
 * Both belong to the screen, not to the composition: the parse is a full walk of the body (up to
 * `BODY_INLINE_LIMIT`) and the folds are the shape the user spent taps arranging. Rotating used to
 * throw away both and show a spinner over a fully expanded document.
 *
 * The flatten is driven from here rather than from a `produceState`, so a fold re-walks the tree
 * once on [Dispatchers.Default] no matter how many times the tree recomposes.
 */
internal class JsonDocumentState(private val scope: CoroutineScope) {

    var parse by mutableStateOf<JsonParseResult>(JsonParseResult.Loading)
        private set

    /** The document flattened to rendered lines, honouring [collapsed]. Empty while working. */
    var lines by mutableStateOf<List<JsonLine>>(emptyList())
        private set

    var collapsed by mutableStateOf<Set<Int>>(emptySet())
        private set

    private var parsedBody: ByteArray? = null
    private var parseJob: Job? = null

    init {
        scope.launch {
            snapshotFlow { parse to collapsed }.collectLatest { (result, folds) ->
                lines = if (result is JsonParseResult.Success) {
                    withContext(Dispatchers.Default) { flattenJson(result.nodes, folds) }
                } else {
                    emptyList()
                }
            }
        }
    }

    /**
     * Parses [body] unless it is the same array this state already parsed — identity, not equality:
     * the bytes come from one load of one body, so the same payload is always the same instance and
     * comparing 1.5 MB of content to decide whether to skip a parse would cost what it saves.
     */
    fun load(body: ByteArray) {
        if (parsedBody === body) return
        parsedBody = body
        parseJob?.cancel()
        parse = JsonParseResult.Loading
        collapsed = emptySet()
        parseJob = scope.launch {
            parse = withContext(Dispatchers.Default) {
                runCatching { JsonParseResult.Success(JsonNode.parseAll(body)) }
                    .getOrElse { JsonParseResult.Failed }
            }
        }
    }

    fun toggleCollapsed(nodeId: Int) {
        collapsed = if (nodeId in collapsed) collapsed - nodeId else collapsed + nodeId
    }

    fun isCollapsed(nodeId: Int): Boolean = nodeId in collapsed
}