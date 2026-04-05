package aam.netstat.internal.data.db

internal data class TransactionSummary(
    val id: Long,
    val type: String,
    val timestamp: Long,
    val status: String,
    val method: String?,
    val url: String?,
    val host: String?,
    val path: String?,
    val statusCode: Int?,
    val requestSize: Long?,
    val responseSize: Long?,
    val durationMs: Long?,
    val contentType: String?,
    val tags: String?,
) {
    fun tagList(): List<String> = tags?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
}
