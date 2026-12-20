package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.common.PillTrailing
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.onFill
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val HTTP_METHODS = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")
private val STATUS_BUCKETS = listOf("2xx", "3xx", "4xx", "5xx", "failed")
private val FRAME_TYPES = listOf("text" to "Text", "binary" to "Binary", "ping" to "Ping / pong", "close" to "Close")

/**
 * The application protocols the row can narrow to (3c). Shown as solid accent pills rather than
 * ▾ menus because each is a single on/off choice, and a chip only appears once something of that
 * protocol has actually been captured.
 */
private val PROTOCOL_KINDS = listOf(
    TransactionKind.GRAPHQL to "GraphQL",
)

/**
 * The list's filter row (design 1b): a leading funnel button that opens the advanced sheet, as
 * quiet as the pills until a filter is on and then accent with an active-count badge, followed by scrollable quick pills — solid accent + circular ✕
 * when active, card + ▾ when inactive. The ▾ pills open the checkbox menus of 2m (multi-select
 * with live per-option counts and a "Custom range…" escape hatch). When the list is scoped to a
 * socket (3i) the row shows the socket, direction and frame-type chips instead.
 */
@Composable
internal fun FilterChipBar(
    filterState: FilterState,
    availableTags: List<String>,
    onFilterChanged: (FilterState) -> Unit,
    onMoreFilters: () -> Unit,
    countFor: suspend (FilterState) -> Int = { 0 },
    /** Protocols with something captured — the "GraphQL" chip of 3c. */
    availableKinds: Set<String> = emptySet(),
    /** Connection protocols captured — a chip each after them: "WebSocket", "MQTT". */
    availableProtocols: List<String> = emptyList(),
    /** GraphQL operations captured, for the "Operation ▾" menu of 3c. */
    operationNames: List<String> = emptyList(),
    /** Message labels on the scoped connection: 3k's "Message ▾". */
    labels: List<String> = emptyList(),
    /** The scope chip's ✕: back to the filter the scope replaced, as the Back gesture does. */
    onLeaveScope: () -> Unit = { onFilterChanged(FilterState(searchQuery = filterState.searchQuery)) },
) {
    val activeCount = listOf(
        filterState.kinds.isNotEmpty(),
        filterState.operationNames.isNotEmpty(),
        filterState.methods.isNotEmpty(),
        filterState.statusCodeRange != null,
        filterState.statusBuckets.isNotEmpty(),
        filterState.includeTags.isNotEmpty(),
        filterState.scopeId != null,
        filterState.frameDirection != null,
        filterState.frameTypes.isNotEmpty(),
        filterState.labels.isNotEmpty(),
        filterState.hasActiveAdvancedFilters(),
        filterState.hasMutes(),
    ).count { it }

    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Leading funnel button + overhanging badge
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .then(if (activeCount > 0) Modifier.shadow(3.dp, RoundedCornerShape(15.dp)) else Modifier)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (activeCount > 0) NetstatColors.Accent else NetstatColors.Card)
                    .clickable(onClick = onMoreFilters),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.FilterAlt,
                    contentDescription = "Filters",
                    tint = if (activeCount > 0) onFill(NetstatColors.Accent) else NetstatColors.TextSecondary,
                    modifier = Modifier.size(17.dp),
                )
            }
            if (activeCount > 0) {
                // 2dp screen-colored ring around the badge dot.
                Box(
                    modifier = Modifier
                        .offset(x = 5.dp, y = (-5).dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(NetstatColors.Screen)
                        .padding(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 17.dp)
                            .widthIn(min = 17.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(NetstatColors.BadgeDot)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            activeCount.toString(),
                            style = NetstatType.Badge.copy(fontSize = 9.5.sp, color = onFill(NetstatColors.BadgeDot)),
                        )
                    }
                }
            }
        }

        if (filterState.isScoped()) {
            ScopeChips(filterState, onFilterChanged, onLeaveScope, countFor, labels)
        } else {
        // Mutes come first: they are the one filter that hides rows the user did not ask about by
        // name, so they stay where a glance at the row finds them. Each is its own chip, removed
        // by itself — unmuting one chatty socket should not bring back the heartbeat of another.
        filterState.mutedConnections.sorted().forEach { key ->
            val remove = { onFilterChanged(filterState.copy(mutedConnections = filterState.mutedConnections - key)) }
            NetstatPill(
                label = "-conn:${connectionChipLabel(key)}",
                selected = true,
                trailing = PillTrailing.Clear,
                onClick = remove,
                onTrailingClick = remove,
            )
        }
        filterState.mutedMessages.sorted().forEach { label ->
            val remove = { onFilterChanged(filterState.copy(mutedMessages = filterState.mutedMessages - label)) }
            NetstatPill(
                label = "-msg:$label",
                selected = true,
                trailing = PillTrailing.Clear,
                onClick = remove,
                onTrailingClick = remove,
            )
        }
        filterState.mutedNames.sorted().forEach { name ->
            val remove = { onFilterChanged(filterState.copy(mutedNames = filterState.mutedNames - name)) }
            NetstatPill(
                label = "-name:$name",
                selected = true,
                trailing = PillTrailing.Clear,
                onClick = remove,
                onTrailingClick = remove,
            )
        }

        // Protocol — GraphQL (3c). First in the row: it changes what every chip after
        // it means, and it is what the header's counts are named after.
        // Several can be on at once: "GraphQL" and "MQTT" show both. One applied from a preset stays
        // visible even before anything of it was captured, so it can be cleared.
        val activeConnectionProtocols = filterState.kinds.filterNot(TransactionKind::isApplicationKind).sorted()
        // A connection that calls itself "graphql" would otherwise get a second chip
        // with the built-in's name that filters by the built-in's kind.
        val connectionChips = (availableProtocols + activeConnectionProtocols)
            .filterNot(TransactionKind::isApplicationKind)
            .distinct()
            .map { it to ConnectionWords.of(it).title }
        (PROTOCOL_KINDS.filter { (kind, _) -> kind in availableKinds || kind in filterState.kinds } + connectionChips)
            .forEach { (kind, label) ->
                val active = kind in filterState.kinds
                val toggle = { onFilterChanged(filterState.withKindToggled(kind)) }
                NetstatPill(
                    label = label,
                    selected = active,
                    trailing = if (active) PillTrailing.Clear else PillTrailing.None,
                    onClick = toggle,
                    onTrailingClick = if (active) toggle else null,
                )
            }

        // Operation ▾ (3c) — only meaningful once the list is narrowed to GraphQL alone. One that a
        // preset brought without it is shown all the same, so that it can be cleared.
        if ((filterState.isOnlyGraphQl && operationNames.isNotEmpty()) || filterState.operationNames.isNotEmpty()) {
            MultiChoicePill(
                title = "Operation",
                choices = (operationNames + filterState.operationNames.sorted()).distinct(),
                selected = filterState.operationNames,
                onSelected = { onFilterChanged(filterState.copy(operationNames = it)) },
                count = { countFor(filterState.copy(operationNames = setOf(it))) },
            )
        }

        // Method
        MultiChoicePill(
            title = "Method",
            choices = (HTTP_METHODS + filterState.methods.sorted()).distinct(),
            selected = filterState.methods,
            onSelected = { onFilterChanged(filterState.copy(methods = it)) },
            count = { countFor(filterState.copy(methods = setOf(it))) },
        )

        // Status — multi-select buckets (2m)
        var statusExpanded by remember { mutableStateOf(false) }
        val statusLabel = when {
            filterState.statusBuckets.isNotEmpty() -> filterState.statusBuckets.sorted().joinToString(",")
            filterState.statusCodeRange != null ->
                "${filterState.statusCodeRange.first}-${filterState.statusCodeRange.last}"
            else -> "Status"
        }
        val statusSelected = filterState.statusBuckets.isNotEmpty() || filterState.statusCodeRange != null
        DropdownFilterPill(
            label = statusLabel,
            selected = statusSelected,
            expanded = statusExpanded,
            onOpen = { statusExpanded = true },
            onClear = { onFilterChanged(filterState.copy(statusBuckets = emptySet(), statusCodeRange = null)) },
            onDismiss = { statusExpanded = false },
        ) {
            STATUS_BUCKETS.forEach { bucket ->
                FilterMenuRow(
                    label = bucket,
                    mono = true,
                    checked = bucket in filterState.statusBuckets,
                    count = { countFor(filterState.copy(statusBuckets = setOf(bucket), statusCodeRange = null)) },
                    onClick = { onFilterChanged(filterState.copy(statusBuckets = filterState.statusBuckets.toggled(bucket))) },
                )
            }
            NetstatMenuDivider()
            Text(
                "Custom range…",
                style = NetstatType.Hint.copy(fontSize = 14.sp, color = NetstatColors.Accent),
                modifier = Modifier
                    .clickable { statusExpanded = false; onMoreFilters() }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            )
        }

        // Tags
        if (availableTags.isNotEmpty()) {
            var tagsExpanded by remember { mutableStateOf(false) }
            DropdownFilterPill(
                label = if (filterState.includeTags.isNotEmpty()) filterState.includeTags.joinToString(", ") else "Tags",
                selected = filterState.includeTags.isNotEmpty(),
                expanded = tagsExpanded,
                onOpen = { tagsExpanded = true },
                onClear = { onFilterChanged(filterState.copy(includeTags = emptySet())) },
                onDismiss = { tagsExpanded = false },
            ) {
                availableTags.forEach { tag ->
                    FilterMenuRow(
                        label = tag,
                        mono = false,
                        checked = tag in filterState.includeTags,
                        count = { countFor(filterState.copy(includeTags = setOf(tag))) },
                        onClick = { onFilterChanged(filterState.copy(includeTags = filterState.includeTags.toggled(tag))) },
                    )
                }
            }
        }

        // Domain (backed by filterState.host; the value is edited in the filters sheet)
        NetstatPill(
            label = filterState.host ?: "Domain",
            selected = filterState.host != null,
            trailing = if (filterState.host != null) PillTrailing.Clear else PillTrailing.Chevron,
            onClick = onMoreFilters,
            onTrailingClick = if (filterState.host != null) {
                { onFilterChanged(filterState.copy(host = null)) }
            } else {
                null
            },
        )
        }
    }
}

/**
 * The chip row while the list is scoped to one connection: `socket:orders` · `Received` · `Type ▾`
 * for a WebSocket (3i), `socket:graphql-ws` · `Message ▾` · `Direction` once its frames read as
 * graphql-ws (3k).
 *
 * The frame-type menu is the raw opcode; it is dropped on a graphql-ws socket, where every frame is
 * text and the message type is the distinction that matters.
 */
@Composable
private fun ScopeChips(
    filterState: FilterState,
    onFilterChanged: (FilterState) -> Unit,
    onLeaveScope: () -> Unit,
    countFor: suspend (FilterState) -> Int,
    labels: List<String>,
) {
    filterState.scopeName?.let { name ->
        NetstatPill(
            label = "${filterState.scopePrefix}:$name",
            selected = true,
            trailing = PillTrailing.Clear,
            onClick = onLeaveScope,
        )
    }

    filterState.frameDirection?.let { direction ->
        NetstatPill(
            label = if (direction == "sent") "Sent" else "Received",
            selected = true,
            trailing = PillTrailing.Clear,
            onClick = { onFilterChanged(filterState.copy(frameDirection = null)) },
        )
    }

    if (labels.isNotEmpty()) {
        MultiChoicePill(
            title = "Message",
            choices = labels,
            selected = filterState.labels,
            onSelected = { onFilterChanged(filterState.copy(labels = it)) },
            count = { countFor(filterState.copy(labels = setOf(it))) },
        )
        return
    }

    var typeExpanded by remember { mutableStateOf(false) }
    DropdownFilterPill(
        label = if (filterState.frameTypes.isNotEmpty()) filterState.frameTypes.sorted().joinToString(",") else "Type",
        selected = filterState.frameTypes.isNotEmpty(),
        expanded = typeExpanded,
        onOpen = { typeExpanded = true },
        onClear = { onFilterChanged(filterState.copy(frameTypes = emptySet())) },
        onDismiss = { typeExpanded = false },
    ) {
        FRAME_TYPES.forEach { (key, label) ->
            FilterMenuRow(
                label = label,
                mono = false,
                checked = key in filterState.frameTypes,
                count = { countFor(filterState.copy(frameTypes = setOf(key))) },
                onClick = { onFilterChanged(filterState.copy(frameTypes = filterState.frameTypes.toggled(key))) },
            )
        }
    }
}

/** A ▾ pill over a set of values: the menu stays open while picking, the label lists the picks. */
@Composable
private fun MultiChoicePill(
    title: String,
    choices: List<String>,
    selected: Set<String>,
    onSelected: (Set<String>) -> Unit,
    count: suspend (String) -> Int,
) {
    var expanded by remember { mutableStateOf(false) }
    DropdownFilterPill(
        label = if (selected.isEmpty()) title else selected.sorted().joinToString(","),
        selected = selected.isNotEmpty(),
        expanded = expanded,
        onOpen = { expanded = true },
        onClear = { onSelected(emptySet()) },
        onDismiss = { expanded = false },
    ) {
        choices.forEach { choice ->
            FilterMenuRow(
                label = choice,
                mono = true,
                checked = choice in selected,
                count = { count(choice) },
                onClick = { onSelected(selected.toggled(choice)) },
            )
        }
    }
}

@Composable
private fun DropdownFilterPill(
    label: String,
    selected: Boolean,
    expanded: Boolean,
    onOpen: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Box {
        // 2m: the label always reopens the menu (status/tags/type are multi-select, so an active
        // chip still has to be amendable); only the ✕ circle clears.
        NetstatPill(
            label = label,
            selected = selected,
            trailing = if (selected) PillTrailing.Clear else PillTrailing.Chevron,
            onClick = onOpen,
            onTrailingClick = if (selected) onClear else null,
        )
        NetstatMenu(expanded = expanded, onDismissRequest = onDismiss, content = menuContent)
    }
}

/**
 * One checkbox row of a chip menu (2m): a 20dp rounded box — filled accent with a white check
 * when selected, a 2dp outline otherwise — the option label, and the live result count.
 */
@Composable
private fun FilterMenuRow(
    label: String,
    mono: Boolean,
    checked: Boolean,
    count: suspend () -> Int,
    onClick: () -> Unit,
) {
    val resolved by produceState<Int?>(null, label) { value = count() }
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .then(
                    if (checked) Modifier.background(NetstatColors.AccentFill)
                    else Modifier.border(2.dp, NetstatColors.DotSeparator, RoundedCornerShape(6.dp)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = NetstatColors.OnAccentFill,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Text(
            label,
            style = if (mono) {
                NetstatType.Value.copy(fontSize = 14.sp, fontFamily = MonoFamily, fontWeight = FontWeight.Medium)
            } else {
                NetstatType.Hint.copy(fontSize = 14.sp, color = NetstatColors.TextPrimary)
            },
            modifier = Modifier.weight(1f),
        )
        Text(resolved?.toString().orEmpty(), style = NetstatType.Meta.copy(fontSize = 11.5.sp))
    }
}

/** True when GraphQL is the only protocol asked for. */
internal val FilterState.isOnlyGraphQl: Boolean get() = kinds == setOf(TransactionKind.GRAPHQL)

/**
 * A protocol chip pressed. An operation exists within GraphQL only, so any other choice of
 * protocols drops it: kept, it would silently hide everything the added protocol was to show.
 */
internal fun FilterState.withKindToggled(kind: String): FilterState {
    val next = copy(kinds = kinds.toggled(kind))
    return if (next.isOnlyGraphQl) next else next.copy(operationNames = emptySet())
}

internal fun Set<String>.toggled(value: String): Set<String> =
    if (value in this) this - value else this + value

internal fun FilterState.hasActiveAdvancedFilters(): Boolean {
    return minDuration != null || maxDuration != null ||
        minSize != null || maxSize != null ||
        host != null || pathContains != null ||
        contentTypes.isNotEmpty() || timeRange != null
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FilterChipBarPreview() {
    NetstatTheme {
        FilterChipBar(
            filterState = FilterState(),
            availableTags = listOf("api-v1", "write"),
            onFilterChanged = {},
            onMoreFilters = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FilterChipBarActivePreview() {
    NetstatTheme {
        FilterChipBar(
            filterState = FilterState(methods = setOf("GET", "POST"), statusBuckets = setOf("2xx")),
            availableTags = listOf("api-v1", "write"),
            onFilterChanged = {},
            onMoreFilters = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FilterChipBarSocketPreview() {
    NetstatTheme {
        FilterChipBar(
            filterState = FilterState(scopeId = 1L, scopeName = "orders", frameDirection = "received"),
            availableTags = emptyList(),
            onFilterChanged = {},
            onMoreFilters = {},
        )
    }
}
