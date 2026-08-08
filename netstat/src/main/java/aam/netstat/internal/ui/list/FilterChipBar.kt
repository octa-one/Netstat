package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val HTTP_METHODS = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")
private val STATUS_GROUPS = listOf("2xx" to (200..299), "3xx" to (300..399), "4xx" to (400..499), "5xx" to (500..599))

/**
 * The list's filter row (design screen 1b): a leading accent funnel button with an
 * active-count badge that opens the advanced sheet, followed by scrollable quick pills —
 * solid accent + circular ✕ when active, card + ▾ (dropdown) when inactive.
 */
@Composable
internal fun FilterChipBar(
    filterState: FilterState,
    availableTags: List<String>,
    onFilterChanged: (FilterState) -> Unit,
    onMoreFilters: () -> Unit,
) {
    val activeCount = listOf(
        filterState.protocol != null,
        filterState.method != null,
        filterState.statusCodeRange != null,
        filterState.statusBuckets.isNotEmpty(),
        filterState.hasError == true,
        filterState.includeTags.isNotEmpty(),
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
                    .width(40.dp)
                    .height(36.dp)
                    .shadow(3.dp, RoundedCornerShape(13.dp))
                    .clip(RoundedCornerShape(13.dp))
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

        // Method
        var methodExpanded by remember { mutableStateOf(false) }
        DropdownFilterPill(
            label = filterState.method ?: "Method",
            selected = filterState.method != null,
            mono = true,
            expanded = methodExpanded,
            onOpen = { methodExpanded = true },
            onClear = { onFilterChanged(filterState.copy(method = null)) },
            onDismiss = { methodExpanded = false },
        ) {
            HTTP_METHODS.forEach { method ->
                DropdownMenuItem(text = { Text(method) }, onClick = {
                    onFilterChanged(filterState.copy(method = method)); methodExpanded = false
                })
            }
        }

        // Status
        var statusExpanded by remember { mutableStateOf(false) }
        val statusLabel = filterState.statusCodeRange?.let { range ->
            STATUS_GROUPS.find { it.second == range }?.first ?: "${range.first}-${range.last}"
        } ?: "Status"
        DropdownFilterPill(
            label = statusLabel,
            selected = filterState.statusCodeRange != null,
            mono = true,
            expanded = statusExpanded,
            onOpen = { statusExpanded = true },
            onClear = { onFilterChanged(filterState.copy(statusCodeRange = null)) },
            onDismiss = { statusExpanded = false },
        ) {
            STATUS_GROUPS.forEach { (name, range) ->
                DropdownMenuItem(text = { Text(name) }, onClick = {
                    onFilterChanged(filterState.copy(statusCodeRange = range)); statusExpanded = false
                })
            }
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
                    val isSelected = tag in filterState.includeTags
                    DropdownMenuItem(
                        text = { Text(if (isSelected) "✓ $tag" else tag) },
                        onClick = {
                            val newTags = if (isSelected) filterState.includeTags - tag else filterState.includeTags + tag
                            onFilterChanged(filterState.copy(includeTags = newTags))
                        },
                    )
                }
            }
        }

        // Domain (backed by filterState.host; the value is edited in the filters sheet)
        FilterPill(
            label = filterState.host ?: "Domain",
            selected = filterState.host != null,
            trailing = if (filterState.host != null) Trailing.Clear else Trailing.Chevron,
            mono = false,
            onClick = {
                if (filterState.host != null) onFilterChanged(filterState.copy(host = null)) else onMoreFilters()
            },
        )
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
    menuContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box {
        FilterPill(
            label = label,
            selected = selected,
            trailing = if (selected) Trailing.Clear else Trailing.Chevron,
            mono = mono,
            onClick = { if (selected) onClear() else onOpen() },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, content = menuContent)
    }
}

private enum class Trailing { None, Chevron, Clear }

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    trailing: Trailing,
    mono: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) NetstatColors.Accent else NetstatColors.Card
    val endPadding = when (trailing) {
        Trailing.Clear -> 7.dp
        Trailing.Chevron -> 6.dp
        Trailing.None -> 13.dp
    }
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(start = 13.dp, end = endPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected && mono) {
            Text(
                text = label,
                style = NetstatType.BadgeLarge.copy(color = Color.White, letterSpacing = 0.03.em),
            )
        } else {
            Text(
                text = label,
                style = NetstatType.Chip.copy(
                    fontSize = 13.sp,
                    color = if (selected) Color.White else NetstatColors.TextSecondary,
                ),
            )
        }
        when (trailing) {
            Trailing.Chevron -> {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.ExpandMore, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(16.dp))
            }
            Trailing.Clear -> {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }
            Trailing.None -> {}
        }
    }
}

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
            filterState = FilterState(
                protocol = "http",
                hasError = true,
                includeTags = setOf("api-v1"),
            ),
            availableTags = listOf("api-v1", "write"),
            onFilterChanged = {},
            onMoreFilters = {},
        )
    }
}
