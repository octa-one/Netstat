package aam.netstat.internal.ui.export

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.export.CurlExporter
import aam.netstat.internal.export.ExportFormat
import aam.netstat.internal.export.HarExporter
import aam.netstat.internal.export.JsonExporter
import aam.netstat.internal.export.PlainTextExporter
import aam.netstat.internal.export.PostmanExporter
import aam.netstat.internal.ui.list.FilterState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Above this many transactions the size estimates are skipped — they cost a full export. */
private const val SIZE_ESTIMATE_LIMIT = 25

/**
 * The export sheet's work (design 2i).
 *
 * Both halves have to outlive the composition. The size estimates are a full export of every
 * transaction in scope, and rotating the sheet used to run them again; the export itself is a file
 * write followed by the Android share sheet, and it ran in the composition's scope, so a rotation
 * mid-export cancelled it and no chooser ever appeared.
 */
internal class ExportViewModel @Inject constructor(
    private val repository: TransactionRepository,
) : ViewModel() {

    /** Real byte sizes per file format, or empty when the scope is too big to estimate. */
    var sizes by mutableStateOf<Map<ExportFormat, Long>>(emptyMap())
        private set

    /** An export is in flight — the rows are disabled so a second tap cannot start another. */
    var exporting by mutableStateOf(false)
        private set

    private var sizeKey: Any? = null
    private var sizeJob: Job? = null

    /** Idempotent per scope, so re-entering the effect after a rotation keeps what it measured. */
    fun estimate(transactionIds: List<Long>?, filterState: FilterState?) {
        val key = transactionIds to filterState
        if (key == sizeKey) return
        sizeKey = key
        sizeJob?.cancel()
        sizeJob = viewModelScope.launch {
            sizes = withContext(Dispatchers.IO) {
                val ids = idsFor(transactionIds, filterState)
                if (ids.size > SIZE_ESTIMATE_LIMIT) {
                    emptyMap()
                } else {
                    val details = repository.getTransactionDetails(ids)
                    ExportFormat.entries
                        .filter { it != ExportFormat.CURL }
                        .associateWith { format -> export(format, details).length.toLong() }
                }
            }
        }
    }

    /**
     * Exports the scope and hands the text back on the main thread. Runs `NonCancellable`: the
     * caller dismisses the sheet as soon as this returns, and an export that stopped halfway
     * because the screen rotated would leave the user with neither a file nor an explanation.
     */
    fun export(
        transactionIds: List<Long>?,
        filterState: FilterState?,
        format: ExportFormat,
        onExported: (String) -> Unit,
    ) {
        if (exporting) return
        exporting = true
        viewModelScope.launch {
            val text = withContext(NonCancellable + Dispatchers.IO) {
                export(format, repository.getTransactionDetails(idsFor(transactionIds, filterState)))
            }
            exporting = false
            onExported(text)
        }
    }

    private suspend fun idsFor(transactionIds: List<Long>?, filterState: FilterState?): List<Long> =
        transactionIds
            ?: filterState?.let { repository.getFilteredTransactionIds(it) }
            ?: repository.getAllTransactionIds()

    private fun export(format: ExportFormat, details: List<TransactionDetail>): String {
        val bodyResolver: (String) -> ByteArray? = { ref -> repository.getBodyBytes(ref) }
        return when (format) {
            ExportFormat.HAR -> HarExporter.export(details, bodyResolver)
            ExportFormat.CURL -> CurlExporter.export(details, bodyResolver)
            ExportFormat.POSTMAN -> PostmanExporter.export(details, bodyResolver)
            ExportFormat.PLAIN_TEXT -> PlainTextExporter.export(details, bodyResolver)
            ExportFormat.JSON -> JsonExporter.export(details, bodyResolver)
        }
    }
}
