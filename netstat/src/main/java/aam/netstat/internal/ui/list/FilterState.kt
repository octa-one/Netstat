package aam.netstat.internal.ui.list

internal data class FilterState(
    val protocol: String? = null,
    val method: String? = null,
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
    val contentType: String? = null,
    val hasError: Boolean? = null,
    val searchQuery: String? = null,
    /**
     * Application protocol the list is narrowed to — the "GraphQL" (3c) and "SSE" (3j) chips.
     * Values come from `TransactionKind`; "graphql" also admits graphql-ws connections and their
     * frames, since those are the same protocol seen over a second transport.
     */
    val kind: String? = null,
    /** GraphQL operation name, from 3c's "Operation ▾" menu. */
    val operationName: String? = null,
    /**
     * Transaction id the list is scoped to: a WebSocket connection (3i/3k) or an SSE stream (3L).
     * Its frames / events replace the normal feed.
     */
    val scopeId: Long? = null,
    /** Display name of [scopeId] for the `socket:orders` / `stream:chat` chip and the header. */
    val scopeName: String? = null,
    /**
     * True when [scopeId] points at a stream rather than a socket, so the chip reads `stream:` and
     * its entries read as events rather than frames. Set by whoever scoped the list.
     */
    val scopeIsStream: Boolean = false,
    /** WebSocket frame direction: "sent" / "received" (1g, 3i). */
    val frameDirection: String? = null,
    /** WebSocket frame opcodes: "text", "binary", "ping", "close" (1g, 3i). */
    val frameTypes: Set<String> = emptySet(),
    /** graphql-ws message types on the scoped socket: "next", "subscribe", "error", … (3k). */
    val messageTypes: Set<String> = emptySet(),
    /** SSE `event:` names on the scoped stream (3L). */
    val eventNames: Set<String> = emptySet(),
) {
    fun isDefault(): Boolean = this == FilterState()

    /**
     * True when the filter targets a connection's sub-entries rather than HTTP transactions — the
     * list then shows only frames / events of the scoped socket or stream (3i, 3k, 3L).
     */
    fun isScoped(): Boolean =
        scopeId != null || frameDirection != null || frameTypes.isNotEmpty() ||
            messageTypes.isNotEmpty() || eventNames.isNotEmpty()

    /** `socket:` for a WebSocket connection, `stream:` for an SSE response — the 3k/3L chip. */
    val scopePrefix: String get() = if (scopeIsStream) "stream" else "socket"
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
    kind?.let { parts += it }
    method?.let { parts += it }
    if (statusBuckets.isNotEmpty()) parts += statusBuckets.sorted().joinToString(",")
    statusCodeRange?.let { parts += "${it.first}-${it.last}" }
    if (hasError == true) parts += "errors only"
    minDuration?.let { parts += "slower than $it ms" }
    minSize?.let { parts += "min ${it / 1024} KB" }
    maxSize?.let { parts += "max ${it / 1024} KB" }
    contentType?.let { parts += it }
    host?.let { parts += it }
    pathContains?.let { parts += "path:$it" }
    operationName?.let { parts += "op:$it" }
    includeTags.forEach { parts += "tag:$it" }
    excludeTags.forEach { parts += "-tag:$it" }
    scopeName?.let { parts += "$scopePrefix:$it" }
    frameDirection?.let { parts += it }
    if (frameTypes.isNotEmpty()) parts += frameTypes.sorted().joinToString(",")
    if (messageTypes.isNotEmpty()) parts += messageTypes.sorted().joinToString(",")
    if (eventNames.isNotEmpty()) parts += eventNames.sorted().joinToString(",")
    return if (parts.isEmpty()) "all transactions" else parts.joinToString(" · ")
}
