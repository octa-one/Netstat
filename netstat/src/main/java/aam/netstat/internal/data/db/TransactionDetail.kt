package aam.netstat.internal.data.db

internal data class TransactionDetail(
    val transaction: TransactionEntity,
    val request: HttpRequestEntity?,
    val response: HttpResponseEntity?,
    val tags: List<String>,
    val timing: TransactionTimingEntity? = null,
)
