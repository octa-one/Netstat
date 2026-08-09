package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.GraphQlErrorCapture
import aam.netstat.internal.data.db.GraphQlErrorSerializer
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.detail.cookies.CookieParser
import aam.netstat.internal.ui.detail.cookies.ParsedCookie
import aam.netstat.internal.ui.detail.tls.CertificateInfo
import aam.netstat.internal.ui.detail.tls.parseCertificateChain
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the modal surfaces of the detail screen are: export, the delete confirmation, the add-tag
 * dialog and the status-code explainer. One slot, because they are all modal — and in the
 * ViewModel, because a rotation used to close whichever one was open.
 */
internal sealed interface DetailDialog {
    data object Export : DetailDialog
    data object ConfirmDelete : DetailDialog
    data object AddTag : DetailDialog
    data object StatusCode : DetailDialog
}

/**
 * Everything the detail screens decode out of a stored row: headers, query string, cookies,
 * GraphQL errors and the certificate chain.
 *
 * All of it is parsing — JSON, percent-encoding, X.509 — and all of it used to happen inside a
 * composition, on whatever thread was composing, again after every configuration change. It is one
 * object rather than five flows because it is one pass over one row.
 */
internal class TransactionSections(
    val requestHeaders: List<Pair<String, List<String>>> = emptyList(),
    val responseHeaders: List<Pair<String, List<String>>> = emptyList(),
    val queryParams: List<QueryParam> = emptyList(),
    val sentCookies: List<Pair<String, String>> = emptyList(),
    val setCookies: List<ParsedCookie> = emptyList(),
    val gqlErrors: List<GraphQlErrorCapture> = emptyList(),
    val certificates: List<CertificateInfo> = emptyList(),
) {
    companion object {
        val EMPTY = TransactionSections()
    }
}

/**
 * The raw columns [sectionsOf] reads. A stream's row changes on every event; these rarely do, so
 * keying the parse on them keeps a live stream from re-decoding its own certificate chain.
 */
private class SectionKey(detail: TransactionDetail) {
    val requestHeaders: String? = detail.request?.headers
    val responseHeaders: String? = detail.response?.headers
    val url: String? = detail.request?.url
    val gqlErrors: String? = detail.response?.gqlErrors
    val certificateChain: String? = detail.response?.certificateChain

    override fun equals(other: Any?): Boolean = other is SectionKey &&
        requestHeaders == other.requestHeaders && responseHeaders == other.responseHeaders &&
        url == other.url && gqlErrors == other.gqlErrors && certificateChain == other.certificateChain

    override fun hashCode(): Int =
        listOf(requestHeaders, responseHeaders, url, gqlErrors, certificateChain).hashCode()
}

private fun sectionsOf(key: SectionKey) = TransactionSections(
    requestHeaders = HeaderParser.parse(key.requestHeaders),
    responseHeaders = HeaderParser.parse(key.responseHeaders),
    // Parsed from the raw query so repeats count once each ("tag=new&tag=sale" is 2 params).
    queryParams = parseQueryParams(key.url ?: ""),
    sentCookies = CookieParser.parseCookieHeader(key.requestHeaders),
    setCookies = CookieParser.parseSetCookieHeaders(key.responseHeaders),
    gqlErrors = GraphQlErrorSerializer.parse(key.gqlErrors),
    certificates = parseCertificateChain(key.certificateChain),
)

/** The same decoding the screens get from the ViewModel, for `@Preview`s that have no ViewModel. */
internal fun sectionsOf(detail: TransactionDetail): TransactionSections = sectionsOf(SectionKey(detail))

internal class TransactionDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted private val transactionId: Long,
) : ViewModel() {

    val detail: Flow<TransactionDetail?> = repository.getTransactionDetail(transactionId)

    private val _dialog = MutableStateFlow<DetailDialog?>(null)
    val dialog: StateFlow<DetailDialog?> = _dialog

    fun openDialog(dialog: DetailDialog) {
        _dialog.value = dialog
    }

    fun closeDialog() {
        _dialog.value = null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val sections: StateFlow<TransactionSections> = detail
        .map { it?.let(::SectionKey) }
        .distinctUntilChanged()
        .mapLatest { key ->
            if (key == null) TransactionSections.EMPTY
            else withContext(Dispatchers.Default) { sectionsOf(key) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionSections.EMPTY)

    /** Adds a user tag to this transaction (detail-screen "+ Add tag" affordance). */
    fun addTag(tag: String) {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { repository.addTag(transactionId, trimmed) }
    }

    fun removeTag(tag: String) {
        viewModelScope.launch { repository.removeTag(transactionId, tag) }
    }

    /**
     * Drops this one transaction and its stored bodies (detail overflow "Delete", 2h) — until now
     * an unwanted row could only be removed by clearing the whole capture.
     */
    fun deleteTransaction() {
        // NonCancellable: the caller pops the screen straight after, which clears this ViewModel.
        viewModelScope.launch(NonCancellable) { repository.deleteTransaction(transactionId) }
    }

    /** WebSocket connection aggregates (used by the WebSocket connection screen). */
    val webSocketStats: Flow<List<WebSocketDirectionStats>> = repository.getWebSocketStats(transactionId)
    val webSocketFrames: Flow<List<WebSocketFrameRecord>> = repository.getWebSocketFrames(transactionId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    @AssistedFactory
    internal interface Factory {
        fun create(transactionId: Long): TransactionDetailViewModel
    }
}
