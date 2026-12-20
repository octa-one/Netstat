package aam.netstat.internal.export

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cURL command of one stored request, or null when it is gone or is not a request. */
internal suspend fun TransactionRepository.curlFor(transactionId: Long): String? = withContext(Dispatchers.IO) {
    runSuspendCatching {
        getTransactionDetails(listOf(transactionId)).firstOrNull()?.let { CurlExporter.exportSingle(it, ::getBodyBytes) }
    }.getOrNull()
}
