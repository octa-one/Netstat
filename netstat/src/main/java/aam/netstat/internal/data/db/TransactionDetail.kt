package aam.netstat.internal.data.db

internal data class TransactionDetail(
    val transaction: EntryEntity,
    val request: HttpRequestEntity?,
    val response: HttpResponseEntity?,
    val tags: List<String>,
    val timing: TransactionTimingEntity? = null,
    /**
     * What hangs off the row, a connection's messages, oldest first. Loaded only by
     * [aam.netstat.internal.data.TransactionRepository.getTransactionDetails], for exports; the
     * detail screens page through their own queries.
     */
    val messages: List<EntryEntity> = emptyList(),
)
