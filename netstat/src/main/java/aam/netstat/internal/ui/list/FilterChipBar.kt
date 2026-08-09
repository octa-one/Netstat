package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.common.PillTrailing
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val HTTP_METHODS = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")
private val STATUS_BUCKETS = listOf("2xx", "3xx", "4xx", "5xx")
private val FRAME_TYPES = listOf("text" to "Text", "binary" to "Binary", "ping" to "Ping / pong", "close" to "Close")

/**
 * The application protocols the row can narrow to (3c / 3j). Shown as solid accent pills rather
 * than ▾ menus because each is a single on/off choice, and a chip only appears once something of
 * that protocol has actually been captured — an app that speaks neither never sees them.
 */
private val PROTOCOL_KINDS = listOf(
    TransactionKind.GRAPHQL to "GraphQL",
    TransactionKind.SSE to "SSE",
)

/**
 * The list's filter row (design 1b): a leading accent funnel button with an active-count badge
 * that opens the advanced sheet, followed by scrollable quick pills — solid accent + circular ✕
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
    /** Protocols with something captured — the "GraphQL" / "SSE" chips of 3c / 3j. */
    availableKinds: Set<String> = emptySet(),
    /** GraphQL operations captured, for the "Operation ▾" menu of 3c. */
    operationNames: List<String> = emptyList(),
    /** graphql-ws message types on the scoped socket, for 3k's "Message ▾". */
    messageTypes: List<String> = emptyList(),
    /** `event:` names on the scoped stream, for 3L's "Event ▾". */
    eventNames: List<String> = emptyList(),
) {
    val activeCount = listOf(
        filterState.protocol != null,
        filterState.kind != null,
        filterState.operationName != null,
        filterState.method != null,
        filterState.statusCodeRange != null,
        filterState.statusBuckets.isNotEmpty(),
        filterState.hasError == true,
        filterState.includeTags.isNotEmpty(),
        filterState.scopeId != null,
        filterState.frameDirection != null,
        filterState.frameTypes.isNotEmpty(),
        filterState.messageTypes.isNotEmpty(),
        filterState.eventNames.isNotEmpty(),
        filterState.hasActiveAdvancedFilters(),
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
                    .shadow(3.dp, RoundedCornerShape(15.dp))
                    .clip(RoundedCornerShape(15.dp))
                    .background(NetstatColors.Accent)
                    .clickable(onClick = onMoreFilters),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.FilterAlt, contentDescription = "Filters", tint = Color.White, modifier = Modifier.size(17.dp))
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
                            style = NetstatType.Badge.copy(fontSize = 9.5.sp, color = Color.White),
                        )
                    }
                }
            }
        }

        if (filterState.isScoped()) {
            ScopeChips(filterState, onFilterChanged, countFor, messageTypes, eventNames)
        } else {
        // Protocol — GraphQL (3c) / SSE (3j). First in the row: it changes what every chip after
        // it means, and it is what the header's counts are named after.
        PROTOCOL_KINDS.filter { (kind, _) -> kind in availableKinds || filterState.kind == kind }
            .forEach { (kind, label) ->
                val active = filterState.kind == kind
                NetstatPill(
                    label = label,
                    selected = active,
                    mono = true,
                    trailing = if (active) PillTrailing.Clear else PillTrailing.None,
                    onClick = {
                        onFilterChanged(
                            // Switching protocol drops the operation filter, which only exists
                            // within GraphQL and would otherwise silently empty the list.
                            filterState.copy(kind = kind.takeIf { !active }, operationName = null)
                        )
                    },
                    onTrailingClick = if (active) {
                        { onFilterChanged(filterState.copy(kind = null, operationName = null)) }
                    } else {
                        null
                    },
                )
            }

        // Operation ▾ (3c) — only meaningful once the list is narrowed to GraphQL.
        if (filterState.kind == TransactionKind.GRAPHQL && operationNames.isNotEmpty()) {
            var operationExpanded by remember { mutableStateOf(false) }
            DropdownFilterPill(
                label = filterState.operationName ?: "Operation",
                selected = filterState.operationName != null,
                mono = filterState.operationName != null,
                expanded = operationExpanded,
                onOpen = { operationExpanded = true },
                onClear = { onFilterChanged(filterState.copy(operationName = null)) },
                onDismiss = { operationExpanded = false },
            ) {
                operationNames.forEach { name ->
                    FilterMenuRow(
                        label = name,
                        mono = true,
                        checked = filterState.operationName == name,
                        count = { countFor(filterState.copy(operationName = name)) },
                        onClick = {
                            onFilterChanged(
                                filterState.copy(operationName = name.takeIf { filterState.operationName != name })
                            )
                            operationExpanded = false
                        },
                    )
                }
            }
        }

        // Method
        var methodExpanded by remember { mutableStateOf(false) }
        DropdownFilterPill(
            label = filterState.method ?: "Method",
            selected = filterState.method != null,
            mono = filterState.method != null,
            expanded = methodExpanded,
            onOpen = { methodExpanded = true },
            onClear = { onFilterChanged(filterState.copy(method = null)) },
            onDismiss = { methodExpanded = false },
        ) {
            HTTP_METHODS.forEach { method ->
                FilterMenuRow(
                    label = method,
                    mono = true,
                    checked = filterState.method == method,
                    count = { countFor(filterState.copy(method = method)) },
                    onClick = {
                        onFilterChanged(filterState.copy(method = method.takeIf { filterState.method != method }))
                        methodExpanded = false
                    },
                )
            }
        }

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
            mono = statusSelected,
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
                mono = false,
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
 * graphql-ws (3k), and `stream:chat` · `Event ▾` for a server-sent-events response (3L).
 *
 * The frame-type menu is the raw opcode; it is dropped on a graphql-ws socket, where every frame is
 * text and the message type is the distinction that matters.
 */
@Composable
private fun ScopeChips(
    filterState: FilterState,
    onFilterChanged: (FilterState) -> Unit,
    countFor: suspend (FilterState) -> Int,
    messageTypes: List<String>,
    eventNames: List<String>,
) {
    filterState.scopeName?.let { name ->
        NetstatPill(
            label = "${filterState.scopePrefix}:$name",
            selected = true,
            trailing = PillTrailing.Clear,
            onClick = { onFilterChanged(FilterState()) },
        )
    }

    if (filterState.scopeIsStream) {
        if (eventNames.isNotEmpty()) {
            var eventExpanded by remember { mutableStateOf(false) }
            DropdownFilterPill(
                label = if (filterState.eventNames.isNotEmpty()) {
                    filterState.eventNames.sorted().joinToString(",")
                } else {
                    "Event"
                },
                selected = filterState.eventNames.isNotEmpty(),
                mono = filterState.eventNames.isNotEmpty(),
                expanded = eventExpanded,
                onOpen = { eventExpanded = true },
                onClear = { onFilterChanged(filterState.copy(eventNames = emptySet())) },
                onDismiss = { eventExpanded = false },
            ) {
                eventNames.forEach { name ->
                    FilterMenuRow(
                        label = name,
                        mono = true,
                        checked = name in filterState.eventNames,
                        count = { countFor(filterState.copy(eventNames = setOf(name))) },
                        onClick = {
                            onFilterChanged(filterState.copy(eventNames = filterState.eventNames.toggled(name)))
                        },
                    )
                }
            }
        }
        return
    }

    filterState.frameDirection?.let { direction ->
        NetstatPill(
            label = if (direction == "sent") "Sent" else "Received",
            selected = true,
            trailing = PillTrailing.Clear,
            onClick = { onFilterChanged(filterState.copy(frameDirection = null)) },
        )
    }

    if (messageTypes.isNotEmpty()) {
        var messageExpanded by remember { mutableStateOf(false) }
        DropdownFilterPill(
            label = if (filterState.messageTypes.isNotEmpty()) {
                filterState.messageTypes.sorted().joinToString(",")
            } else {
                "Message"
            },
            selected = filterState.messageTypes.isNotEmpty(),
            mono = filterState.messageTypes.isNotEmpty(),
            expanded = messageExpanded,
            onOpen = { messageExpanded = true },
            onClear = { onFilterChanged(filterState.copy(messageTypes = emptySet())) },
            onDismiss = { messageExpanded = false },
        ) {
            messageTypes.forEach { type ->
                FilterMenuRow(
                    label = type,
                    mono = true,
                    checked = type in filterState.messageTypes,
                    count = { countFor(filterState.copy(messageTypes = setOf(type))) },
                    onClick = {
                        onFilterChanged(filterState.copy(messageTypes = filterState.messageTypes.toggled(type)))
                    },
                )
            }
        }
        return
    }

    var typeExpanded by remember { mutableStateOf(false) }
    DropdownFilterPill(
        label = if (filterState.frameTypes.isNotEmpty()) filterState.frameTypes.sorted().joinToString(",") else "Type",
        selected = filterState.frameTypes.isNotEmpty(),
        mono = filterState.frameTypes.isNotEmpty(),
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

@Composable
private fun DropdownFilterPill(
    label: String,
    selected: Boolean,
    mono: Boolean,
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
            mono = mono,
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
                    if (checked) Modifier.background(NetstatColors.Accent)
                    else Modifier.border(2.dp, NetstatColors.DotSeparator, RoundedCornerShape(6.dp)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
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

private fun Set<String>.toggled(value: String): Set<String> =
    if (value in this) this - value else this + value

internal fun FilterState.hasActiveAdvancedFilters(): Boolean {
    return minDuration != null || maxDuration != null ||
        minSize != null || maxSize != null ||
        host != null || pathContains != null ||
        contentType != null || timeRange != null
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
            filterState = FilterState(method = "GET", statusBuckets = setOf("2xx")),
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
