package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.ConnectionWords

internal data class FilterState(
    /** HTTP methods, OR-combined like every set here. */
    val methods: Set<String> = emptySet(),
    val statusCodeRange: IntRange? = null,
    /**
     * Multi-select status buckets from the filters sheet (1g) and the status chip menu (2m).
     * Values: "2xx", "3xx", "4xx", "5xx", "failed". OR-combined in the query. Independent of
     * the single [statusCodeRange] used by a custom range.
     */
    val statusBuckets: Set<String> = emptySet(),
    val minDuration: Long? = null,
    val maxDuration: Long? = null,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val host: String? = null,
    val pathContains: String? = null,
    val includeTags: Set<String> = emptySet(),
    val excludeTags: Set<String> = emptySet(),
    val timeRange: LongRange? = null,
    /** Fragments of a content type (`json`, `image`), any of which may match. */
    val contentTypes: Set<String> = emptySet(),
    val searchQuery: String? = null,
    /**
     * Protocols the list is narrowed to — the "GraphQL" (3c) and "MQTT" chips.
     * Values come from `TransactionKind`; "graphql" also admits graphql-ws connections and their
     * frames, since those are the same protocol seen over a second transport.
     */
    val kinds: Set<String> = emptySet(),
    /** GraphQL operation names, from 3c's "Operation ▾" menu. */
    val operationNames: Set<String> = emptySet(),
    /**
     * Transaction id of the connection the list is scoped to (3i/3k). Its messages replace the
     * normal feed.
     */
    val scopeId: Long? = null,
    /** Display name of [scopeId] for the `socket:orders` chip and the header. */
    val scopeName: String? = null,
    /** The wire protocol of the scoped connection — its chip prefix and what its entries are called. */
    val scopeProtocol: String? = null,
    /** WebSocket frame direction: "sent" / "received" (1g, 3i). */
    val frameDirection: String? = null,
    /** WebSocket frame opcodes: "text", "binary", "ping", "close" (1g, 3i). */
    val frameTypes: Set<String> = emptySet(),
    /**
     * Message labels on the scoped connection: graphql-ws message types on a socket ("next",
     * "subscribe", … — 3k's "Message ▾").
     */
    val labels: Set<String> = emptySet(),
    /**
     * Connections whose messages are hidden from the timeline, by [connectionKey] — the chatty
     * socket a QA pass is not about. The connection's own row stays, so the list still says it
     * exists; only its messages go. Keyed by host + path rather than by id so a preset can
     * carry it into the next session.
     */
    val mutedConnections: Set<String> = emptySet(),
    /**
     * Message labels hidden from the timeline, by [messageLabel]: a graphql-ws `ka`, an
     * MQTT `PINGREQ`. Generic labels ([isMutableLabel]) are never offered —
     * muting `text` would hide every plain frame there is.
     */
    val mutedMessages: Set<String> = emptySet(),
    /**
     * Message names hidden from the timeline: what a message is *about* — a graphql-ws frame's
     * operation, an MQTT topic. Where [mutedMessages] hides a kind (every `ka`), this hides one
     * subject (one chatty subscription) whatever kind its messages are.
     */
    val mutedNames: Set<String> = emptySet(),
) {
    fun isDefault(): Boolean = this == FilterState()

    /** Whether anything is muted — the mutes are filters, but they never narrow to sub-entries. */
    fun hasMutes(): Boolean =
        mutedConnections.isNotEmpty() || mutedMessages.isNotEmpty() || mutedNames.isNotEmpty()

    /**
     * True when the filter targets a connection's sub-entries rather than HTTP transactions — the
     * list then shows only messages of the scoped connection (3i, 3k).
     */
    fun isScoped(): Boolean =
        scopeId != null || frameDirection != null || frameTypes.isNotEmpty() ||
            labels.isNotEmpty()

    /** `socket:` for a WebSocket, the protocol id for any other connection (`mqtt:`). */
    val scopePrefix: String
        get() = ConnectionWords.of(scopeProtocol).scopePrefix
}

/** The status buckets that together mean "something went wrong". */
internal val ERROR_BUCKETS = setOf("4xx", "5xx", "failed")

/**
 * This filter narrowed to errors, or to everything that is not one: how `error=true` of a preset
 * is read. There is no such field, since the status buckets say the same and can be seen and
 * edited. Null when the status already asked for leaves nothing (`status=2xx;error=true`).
 */
internal fun FilterState.narrowedToErrors(errors: Boolean): FilterState? {
    val buckets = if (errors) ERROR_BUCKETS else setOf("2xx", "3xx")
    if (statusCodeRange != null) {
        val first = if (errors) maxOf(statusCodeRange.first, 400) else statusCodeRange.first
        val last = if (errors) statusCodeRange.last else minOf(statusCodeRange.last, 399)
        return if (first <= last) copy(statusCodeRange = first..last) else null
    }
    if (statusBuckets.isEmpty()) return copy(statusBuckets = buckets)
    val left = statusBuckets intersect buckets
    return if (left.isEmpty()) null else copy(statusBuckets = left)
}

/** One connection the list is asked to scope to (3i). */
internal class ScopeTarget(
    val id: Long,
    val name: String,
    /** The connection's wire protocol; null for a WebSocket row from an older build. */
    val protocol: String? = null,
) {
    val prefix: String get() = ConnectionWords.of(protocol).scopePrefix
}

/**
 * Whether [name] is already spoken for.
 *
 * Case-insensitive on purpose: a preset is reached for by name, and "Failures" next to "failures"
 * is two chips nobody can tell apart. They count as one name.
 */
internal fun Collection<String>.reserves(name: String): Boolean {
    val trimmed = name.trim()
    return any { it.equals(trimmed, ignoreCase = true) }
}

/** The presets from this list whose names no preset in [others] has taken. */
internal fun List<Pair<String, FilterState>>.notNamedIn(
    others: List<Pair<String, FilterState>>,
): List<Pair<String, FilterState>> {
    val taken = others.map { it.first }
    return filterNot { taken.reserves(it.first) }
}

/** Human-readable summary of a saved preset's filters — "POST · 4xx,5xx · tag:checkout" (2n/1k). */
internal fun FilterState.describe(): String {
    val parts = mutableListOf<String>()
    if (kinds.isNotEmpty()) parts += kinds.sorted().joinToString(",")
    if (methods.isNotEmpty()) parts += methods.sorted().joinToString(",")
    if (statusBuckets.isNotEmpty()) parts += statusBuckets.sorted().joinToString(",")
    statusCodeRange?.let { parts += "${it.first}-${it.last}" }
    minDuration?.let { parts += "slower than $it ms" }
    minSize?.let { parts += "min ${it / 1024} KB" }
    maxSize?.let { parts += "max ${it / 1024} KB" }
    if (contentTypes.isNotEmpty()) parts += contentTypes.sorted().joinToString(",")
    host?.let { parts += it }
    pathContains?.let { parts += "path:$it" }
    operationNames.sorted().forEach { parts += "op:$it" }
    includeTags.forEach { parts += "tag:$it" }
    excludeTags.forEach { parts += "-tag:$it" }
    scopeName?.let { parts += "$scopePrefix:$it" }
    frameDirection?.let { parts += it }
    if (frameTypes.isNotEmpty()) parts += frameTypes.sorted().joinToString(",")
    if (labels.isNotEmpty()) parts += labels.sorted().joinToString(",")
    mutedConnections.sorted().forEach { parts += "-conn:${connectionDisplay(it)}" }
    mutedMessages.sorted().forEach { parts += "-msg:$it" }
    mutedNames.sorted().forEach { parts += "-name:$it" }
    return if (parts.isEmpty()) "all transactions" else parts.joinToString(" · ")
}

/**
 * The identity a mute is keyed by: host + path, exactly as captured (`echo.websocket.org/`).
 * Unambiguous because a host never contains a slash and a path always starts with one. The query
 * builds the same string from `http_requests`, so the two must not drift.
 */
internal fun connectionKey(host: String?, path: String?): String = host.orEmpty() + path.orEmpty()

/** [connectionKey] as it reads in a menu or a message: a bare `/` path says nothing, so it is dropped. */
internal fun connectionDisplay(key: String): String = key.removeSuffix("/").ifEmpty { key }

/**
 * [connectionDisplay] short enough for a filter chip, which sits in a row of others:
 * `stream.wikimedia.org/…/recentchange`. The host and the last segment are what tell two
 * connections apart; the middle of the path rarely is.
 */
internal fun connectionChipLabel(key: String): String {
    val display = connectionDisplay(key)
    val slash = display.indexOf('/')
    if (slash < 0) return display
    val segments = display.substring(slash + 1).split('/').filter { it.isNotEmpty() }
    return if (segments.size <= 1) display else display.substring(0, slash) + "/…/" + segments.last()
}

/**
 * What a message *is*, as one word: its protocol's label (a graphql-ws message type), else the
 * opcode. The query reads the same `COALESCE(label, subtype)`.
 */
internal fun messageLabel(label: String?, subtype: String?): String? = label ?: subtype

/**
 * Whether hiding [label] hides a *kind* of message rather than all of them. `text` and `binary`
 * are every plain frame, `event` / `message` say no more than that, and a close frame is the
 * one thing that says how a socket ended.
 */
internal fun isMutableLabel(label: String?): Boolean =
    !label.isNullOrBlank() && label !in GENERIC_LABELS

private val GENERIC_LABELS = setOf("text", "binary", "close", "event", "message")

/**
 * Whether the filter leaves out any top-level row. Mutes do not count: they hide a connection's
 * messages, never the connection.
 */
internal fun FilterState.narrowsRows(): Boolean {
    val none = FilterState()
    return !searchQuery.isNullOrBlank() || copy(
        searchQuery = none.searchQuery,
        mutedConnections = none.mutedConnections,
        mutedMessages = none.mutedMessages,
        mutedNames = none.mutedNames,
    ) != none
}
