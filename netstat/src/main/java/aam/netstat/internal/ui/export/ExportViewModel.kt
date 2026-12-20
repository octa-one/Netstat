package aam.netstat.internal.ui.export

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.export.ExportFormat
import aam.netstat.internal.export.exporter
import aam.netstat.internal.ui.common.MAX_CLIPBOARD_CHARS
import aam.netstat.internal.ui.list.FilterState
import aam.netstat.internal.util.runSuspendCatching
import android.content.Context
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
import okio.Buffer
import okio.BufferedSink
import okio.Sink
import okio.Timeout
import okio.buffer
import okio.sink
import java.io.File
import javax.inject.Inject

/** Above this many transactions the size estimates are skipped — they cost a full export. */
private const val SIZE_ESTIMATE_LIMIT = 25

/**
 * The same for what hangs off them: one socket can carry any number of frames, and the estimate
 * runs on its own the moment the sheet opens, before anything was asked for.
 */
private const val SIZE_ESTIMATE_MESSAGE_LIMIT = 2_000
private const val SIZE_ESTIMATE_MESSAGE_BYTES = 1_000_000L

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
    private val context: Context,
) : ViewModel() {

    /** Real byte sizes per file format, or empty when the scope is too big to estimate. */
    var sizes by mutableStateOf<Map<ExportFormat, Long>>(emptyMap())
        private set

    /** An export is in flight — the rows are disabled so a second tap cannot start another. */
    var exporting by mutableStateOf(false)
        private set

    /** An export that is done and has not been shown yet. */
    var finished by mutableStateOf<Finished?>(null)
        private set

    private var abandoned = false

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
                if (
                    ids.size > SIZE_ESTIMATE_LIMIT ||
                    repository.hasManyMessages(ids, SIZE_ESTIMATE_MESSAGE_LIMIT, SIZE_ESTIMATE_MESSAGE_BYTES)
                ) {
                    emptyMap()
                } else {
                    ExportFormat.entries.filter { it != ExportFormat.CURL }.mapNotNull { format ->
                        runSuspendCatching {
                            val counter = CountingSink()
                            counter.buffer().use { write(ids, format, it) }
                            format to counter.bytes
                        }.getOrNull()
                    }.toMap()
                }
            }
        }
    }

    /**
     * Exports the scope and leaves what came of it in [finished] — state rather than a callback, which
     * after a rotation would still hold the activity and the clipboard of the old one. Runs `NonCancellable`: the
     * caller dismisses the sheet as soon as this returns, and an export that stopped halfway
     * because the screen rotated would leave the user with neither a file nor an explanation.
     */
    fun export(
        transactionIds: List<Long>?,
        filterState: FilterState?,
        format: ExportFormat,
    ) {
        if (exporting) return
        exporting = true
        abandoned = false
        viewModelScope.launch {
            val outcome = withContext(NonCancellable + Dispatchers.IO) {
                try {
                    writeFile(idsFor(transactionIds, filterState), format)
                } catch (_: Throwable) {
                    // A full disk, or one body too large for the memory there is.
                    ExportOutcome.Failed
                }
            }
            exporting = false
            if (!abandoned) finished = Finished(format, outcome)
        }
    }

    /** The sheet has shown what came of the export, or was closed before it was done. */
    fun close() {
        abandoned = exporting
        finished = null
    }

    private suspend fun writeFile(ids: List<Long>, format: ExportFormat): ExportOutcome {
        val dir = File(context.cacheDir, "netstat_exports").apply { mkdirs() }
        // One export at a time is kept: each is a copy of the capture, and nothing else clears them.
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "netstat_export.${format.extension}")
        try {
            file.sink().buffer().use { write(ids, format, it) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        // UTF-8 is never shorter than its characters, so a file this small is a string this small.
        if (format == ExportFormat.CURL && file.length() <= MAX_CLIPBOARD_CHARS) {
            val text = file.readText()
            file.delete()
            return if (text.isBlank()) ExportOutcome.Nothing else ExportOutcome.Text(text)
        }
        return ExportOutcome.Saved(file)
    }

    private suspend fun write(ids: List<Long>, format: ExportFormat, sink: BufferedSink) {
        val document = format.exporter().open(sink) { ref -> repository.getBodyBytes(ref) }
        repository.forEachTransactionDetail(ids, document::add)
        document.finish()
    }

    private suspend fun idsFor(transactionIds: List<Long>?, filterState: FilterState?): List<Long> =
        transactionIds
            ?: filterState?.let { repository.getFilteredTransactionIds(it) }
            ?: repository.getAllTransactionIds()
}

internal class Finished(val format: ExportFormat, val outcome: ExportOutcome)

/** What an export left behind. */
internal sealed interface ExportOutcome {
    /** Short enough for the clipboard. */
    class Text(val text: String) : ExportOutcome
    class Saved(val file: File) : ExportOutcome
    /** The scope holds nothing the format can carry — a socket has no cURL command. */
    data object Nothing : ExportOutcome
    data object Failed : ExportOutcome
}

/** Counts what is written and keeps none of it. */
private class CountingSink : Sink {
    var bytes = 0L
        private set

    override fun write(source: Buffer, byteCount: Long) {
        source.skip(byteCount)
        bytes += byteCount
    }

    override fun flush() = Unit
    override fun timeout(): Timeout = Timeout.NONE
    override fun close() = Unit
}
