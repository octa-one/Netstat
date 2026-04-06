package aam.netstat.internal.ui.list

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val HTTP_METHODS = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")
private val STATUS_GROUPS = listOf("2xx" to (200..299), "3xx" to (300..399), "4xx" to (400..499), "5xx" to (500..599))

@Composable
internal fun FilterChipBar(
    filterState: FilterState,
    availableTags: List<String>,
    onFilterChanged: (FilterState) -> Unit,
    onMoreFilters: () -> Unit,
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Protocol chip
        var protocolExpanded by remember { mutableStateOf(false) }
        val protocolLabel = when (filterState.protocol) {
            "http" -> "HTTP"
            "websocket" -> "WebSocket"
            else -> "Protocol"
        }
        FilterChip(
            selected = filterState.protocol != null,
            onClick = { protocolExpanded = true },
            label = { Text(protocolLabel) },
        )
        DropdownMenu(expanded = protocolExpanded, onDismissRequest = { protocolExpanded = false }) {
            DropdownMenuItem(text = { Text("All") }, onClick = {
                onFilterChanged(filterState.copy(protocol = null))
                protocolExpanded = false
            })
            DropdownMenuItem(text = { Text("HTTP") }, onClick = {
                onFilterChanged(filterState.copy(protocol = "http"))
                protocolExpanded = false
            })
            DropdownMenuItem(text = { Text("WebSocket") }, onClick = {
                onFilterChanged(filterState.copy(protocol = "websocket"))
                protocolExpanded = false
            })
        }

        // Method chip
        var methodExpanded by remember { mutableStateOf(false) }
        FilterChip(
            selected = filterState.method != null,
            onClick = { methodExpanded = true },
            label = { Text(filterState.method ?: "Method") },
        )
        DropdownMenu(expanded = methodExpanded, onDismissRequest = { methodExpanded = false }) {
            DropdownMenuItem(text = { Text("All") }, onClick = {
                onFilterChanged(filterState.copy(method = null))
                methodExpanded = false
            })
            HTTP_METHODS.forEach { method ->
                DropdownMenuItem(text = { Text(method) }, onClick = {
                    onFilterChanged(filterState.copy(method = method))
                    methodExpanded = false
                })
            }
        }

        // Status chip
        var statusExpanded by remember { mutableStateOf(false) }
        val statusLabel = filterState.statusCodeRange?.let { range ->
            STATUS_GROUPS.find { it.second == range }?.first ?: "${range.first}-${range.last}"
        }
        FilterChip(
            selected = filterState.statusCodeRange != null,
            onClick = { statusExpanded = true },
            label = { Text(statusLabel ?: "Status") },
        )
        DropdownMenu(expanded = statusExpanded, onDismissRequest = { statusExpanded = false }) {
            DropdownMenuItem(text = { Text("All") }, onClick = {
                onFilterChanged(filterState.copy(statusCodeRange = null))
                statusExpanded = false
            })
            STATUS_GROUPS.forEach { (name, range) ->
                DropdownMenuItem(text = { Text(name) }, onClick = {
                    onFilterChanged(filterState.copy(statusCodeRange = range))
                    statusExpanded = false
                })
            }
        }

        // Tags chip
        if (availableTags.isNotEmpty()) {
            var tagsExpanded by remember { mutableStateOf(false) }
            FilterChip(
                selected = filterState.includeTags.isNotEmpty(),
                onClick = { tagsExpanded = true },
                label = {
                    Text(
                        if (filterState.includeTags.isNotEmpty())
                            filterState.includeTags.joinToString(", ")
                        else "Tags"
                    )
                },
            )
            DropdownMenu(expanded = tagsExpanded, onDismissRequest = { tagsExpanded = false }) {
                DropdownMenuItem(text = { Text("Clear") }, onClick = {
                    onFilterChanged(filterState.copy(includeTags = emptySet()))
                    tagsExpanded = false
                })
                availableTags.forEach { tag ->
                    val isSelected = tag in filterState.includeTags
                    DropdownMenuItem(
                        text = { Text(if (isSelected) "\u2713 $tag" else tag) },
                        onClick = {
                            val newTags = if (isSelected) filterState.includeTags - tag
                            else filterState.includeTags + tag
                            onFilterChanged(filterState.copy(includeTags = newTags))
                        },
                    )
                }
            }
        }

        // Error-only chip
        FilterChip(
            selected = filterState.hasError == true,
            onClick = {
                onFilterChanged(filterState.copy(hasError = if (filterState.hasError == true) null else true))
            },
            label = { Text("Errors") },
        )

        // More filters
        FilterChip(
            selected = filterState.hasActiveAdvancedFilters(),
            onClick = onMoreFilters,
            label = { Text("More filters") },
        )
    }
}

private fun FilterState.hasActiveAdvancedFilters(): Boolean {
    return minDuration != null || maxDuration != null ||
        minSize != null || maxSize != null ||
        host != null || pathContains != null ||
        contentType != null || timeRange != null
}
