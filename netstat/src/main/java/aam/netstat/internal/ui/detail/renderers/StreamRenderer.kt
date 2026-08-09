package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.protocol.SseEvent
import aam.netstat.internal.protocol.SseParser
import aam.netstat.internal.protocol.isEventStream
import aam.netstat.internal.ui.common.KeyBadge
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.detail.BodySearchOptions
import aam.netstat.internal.ui.detail.CodeSurface
import aam.netstat.internal.ui.detail.EmptyBodyState
import aam.netstat.internal.ui.detail.highlightSearch
import aam.netstat.internal.ui.detail.json.JsonNode
import aam.netstat.internal.ui.detail.searchCount
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The label design 3m gives this view, ahead of Raw and Hex. */
internal const val STREAM_LABEL = "Stream"

/**
 * Design 3m — a `text/event-stream` body read as what it is for: the text the events were carrying,
 * joined back together.
 *
 * Raw shows the wire format, which for a token stream is a thousand `data: {"delta":"…"}` lines
 * with the answer scattered one word per line. This view puts the answer back.
 */
internal class StreamRenderer : BodyRenderer {
    /** The joined text always wraps; there is no line structure left to preserve. */
    override val supportsWrap: Boolean = false

    override fun canRender(contentType: String, body: ByteArray): Boolean = isEventStream(contentType)

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        StreamBody(body = body, params = params, modifier = modifier)
    }
}

/**
 * What joining the stream produced, and how.
 *
 * @param path the JSON path the text was taken from, e.g. ".delta". Null when the events were not
 *   JSON and their `data` was joined verbatim — which the info bar then says, so nobody reads the
 *   result as a field that does not exist.
 * @param candidates every string-valued path that appeared in the events, so the guess can be
 *   overridden when a stream carries more than one text field.
 */
internal class StreamJoin(
    val text: String,
    val fieldCount: Int,
    val path: String?,
    val candidates: List<String>,
)

@Composable
internal fun StreamBody(
    body: ByteArray,
    params: RenderParams,
    modifier: Modifier = Modifier,
    options: BodySearchOptions = BodySearchOptions(),
    onMatchesChanged: (Int) -> Unit = {},
    bottomInset: Dp = 0.dp,
    /** Draws the caret and keeps the view pinned to the tail — only true while the stream runs. */
    streaming: Boolean = false,
) {
    val events = remember(body) { parseEvents(body) }
    // Which field is being joined, and whether the view is pinned to the tail, are choices the
    // reader made about this body — saved, so a rotation does not undo them.
    var chosenPath by rememberSaveable(body) { mutableStateOf<String?>(null) }
    val join = remember(events, chosenPath) { joinStreamData(events, chosenPath) }

    // Following the tail only means anything while more is coming; a finished stream opens at the
    // top like every other body.
    var followTail by rememberSaveable(body) { mutableStateOf(streaming) }
    val scrollState = rememberScrollState()
    LaunchedEffect(join.text, followTail) {
        if (followTail) scrollState.scrollTo(scrollState.maxValue)
    }

    LaunchedEffect(join.text, params.searchQuery, options) {
        onMatchesChanged(searchCount(join.text, params.searchQuery, options))
    }

    if (events.isEmpty()) {
        EmptyBodyState(
            title = "No events yet",
            modifier = modifier,
            message = "The stream is open but has not delivered an event. Raw shows the bytes that " +
                "did arrive.",
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        StreamInfoBar(
            join = join,
            streaming = streaming,
            followTail = followTail,
            onToggleFollow = { followTail = !followTail },
            onPickPath = { chosenPath = it },
        )
        CodeSurface(Modifier.fillMaxSize()) {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 14.dp)
                        .padding(bottom = bottomInset),
                    // 3m sets the text against the bottom, so a stream that has not filled the
                    // view yet still grows from where the next token will land.
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = highlightSearch(join.text, params.searchQuery, options),
                        style = NetstatType.Code.copy(lineHeight = 22.sp),
                    )
                    if (streaming) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            Modifier
                                .width(8.dp)
                                .height(14.dp)
                                .background(RolePalette.Green.content)
                        )
                    }
                }
            }
        }
    }
}

/**
 * `128 data fields joined · 1.7 KB of text`, the path that was joined, and the follow-the-tail
 * toggle. The path is a chip and, when the events carry more than one text field, a menu — the
 * inspector picked one, and the user has to be able to see and change which.
 */
@Composable
private fun StreamInfoBar(
    join: StreamJoin,
    streaming: Boolean,
    followTail: Boolean,
    onToggleFollow: () -> Unit,
    onPickPath: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NetstatColors.Screen)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = buildString {
                append(join.fieldCount)
                append(if (join.fieldCount == 1) " data field" else " data fields")
                append(if (join.path != null) " joined · " else " concatenated · ")
                append(formatSize(join.text.length.toLong()))
                append(" of text")
            },
            style = NetstatType.Meta.copy(fontSize = 11.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (join.candidates.size > 1) {
            var open by remember { mutableStateOf(false) }
            Box {
                Box(Modifier.clickable { open = true }) {
                    KeyBadge("delta path: ${join.path}", tone = RolePalette.Muted, mono = true)
                }
                NetstatMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                ) {
                    join.candidates.forEach { candidate ->
                        NetstatMenuItem(
                            text = candidate,
                            onClick = { open = false; onPickPath(candidate) },
                        )
                    }
                }
            }
        } else if (join.path != null) {
            KeyBadge("delta path: ${join.path}", tone = RolePalette.Muted, mono = true)
        }
        if (streaming) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(NetstatShapes.Chip)
                    .background(if (followTail) NetstatColors.AccentContainer else NetstatColors.Field)
                    .clickable(onClick = onToggleFollow),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.ArrowDownward,
                    contentDescription = "Follow the tail",
                    tint = if (followTail) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** Re-reads the stored bytes as SSE. The capture already parsed them once, but the file is the
 *  record and re-parsing it keeps this view honest about what is actually on disk. */
private fun parseEvents(body: ByteArray): List<SseEvent> {
    val parser = SseParser()
    return buildList {
        addAll(parser.feed(body))
        addAll(parser.finish())
    }.filter { it.kind == SseEvent.Kind.Event }
}

/** Paths appearing in fewer than this share of events are not the stream's text carrier. */
private const val PATH_QUORUM = 0.6

/**
 * Joins the events' text.
 *
 * When every event's `data` is a JSON object, the same string field usually carries the increment
 * — `.delta`, `.text`, `.choices[0].delta.content`. That field is found rather than assumed: the
 * string-valued paths present in most events are collected and the one carrying the most text
 * wins, because a stream's id or model name repeats identically while its delta accumulates.
 *
 * [preferredPath] overrides the guess. When no path qualifies the raw `data` values are
 * concatenated, and the caller says so instead of naming a field.
 */
internal fun joinStreamData(events: List<SseEvent>, preferredPath: String? = null): StreamJoin {
    if (events.isEmpty()) return StreamJoin("", 0, null, emptyList())

    val perEvent = events.map { event ->
        runCatching { JsonNode.parse(event.data.toByteArray(Charsets.UTF_8)) }
            .getOrNull()
            ?.let { node -> buildMap { collectStrings(node, "", this) } }
            .orEmpty()
    }
    val jsonEvents = perEvent.count { it.isNotEmpty() }
    val quorum = (events.size * PATH_QUORUM).toInt().coerceAtLeast(1)

    val totals = mutableMapOf<String, Int>()
    val occurrences = mutableMapOf<String, Int>()
    perEvent.forEach { fields ->
        fields.forEach { (path, value) ->
            totals[path] = (totals[path] ?: 0) + value.length
            occurrences[path] = (occurrences[path] ?: 0) + 1
        }
    }
    val candidates = totals.keys
        .filter { (occurrences[it] ?: 0) >= quorum }
        .sortedByDescending { totals[it] ?: 0 }

    val path = preferredPath?.takeIf { it in candidates }
        ?: candidates.firstOrNull()?.takeIf { jsonEvents >= quorum }

    val text = if (path != null) {
        perEvent.joinToString("") { it[path].orEmpty() }
    } else {
        events.joinToString("") { it.data }
    }
    return StreamJoin(
        text = text,
        fieldCount = events.size,
        path = path,
        candidates = if (path != null) candidates else emptyList(),
    )
}

/** Every string leaf of [node], keyed by its dotted path — the candidates for the delta field. */
private fun collectStrings(node: JsonNode, path: String, out: MutableMap<String, String>) {
    when (node) {
        is JsonNode.StringNode -> if (path.isNotEmpty()) out[path] = node.value
        is JsonNode.ObjectNode -> node.entries.forEach { (key, value) ->
            collectStrings(value, "$path.$key", out)
        }
        is JsonNode.ArrayNode -> node.elements.forEachIndexed { index, value ->
            collectStrings(value, "$path[$index]", out)
        }
        else -> Unit
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 320)
@Composable
private fun StreamRendererPreview() {
    val wire = buildString {
        append("event: message_start\ndata: {\"model\":\"m-4\",\"role\":\"assistant\"}\n\n")
        listOf("Ada Lovelace ", "worked with ", "Charles Babbage ", "on the Analytical Engine.")
            .forEach { append("event: token\ndata: {\"delta\":\"$it\"}\n\n") }
    }
    NetstatTheme {
        StreamBody(body = wire.toByteArray(), params = RenderParams(), streaming = true)
    }
}
