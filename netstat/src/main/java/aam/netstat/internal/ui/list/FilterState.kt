package aam.netstat.internal.ui.list

internal data class FilterState(
    val protocol: String? = null,
    val method: String? = null,
    val statusCodeRange: IntRange? = null,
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
) {
    fun isDefault(): Boolean = this == FilterState()
}
