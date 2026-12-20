package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.detail.renderers.BodyView
import aam.netstat.internal.ui.detail.renderers.HEX_LABEL
import aam.netstat.internal.ui.detail.renderers.ImageRenderer
import aam.netstat.internal.ui.detail.renderers.otherBodyViews
import aam.netstat.internal.ui.detail.renderers.resolveBodyViews
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Header list as the cards read it: name, then every value sent under that name. */
internal typealias BodyHeaders = List<Pair<String, List<String>>>

/**
 * A loaded request or response body: the bytes (when it is small enough to hold), the file behind
 * it, the views it can be shown as, and its parsed headers.
 *
 * Everything here costs disk. It is produced once per body on [Dispatchers.IO] instead of inside
 * the composition, where the read used to run on whatever thread happened to be composing.
 */
internal class BodyPayload(
    val bytes: ByteArray?,
    val file: File?,
    val views: List<BodyView>,
    val headers: BodyHeaders,
    val contentType: String?,
    val loading: Boolean = false,
) {
    /** What the body was not recognised as, but can be read as if the reader says so. */
    val otherViews: List<BodyView> = otherBodyViews(views, inMemory = bytes != null)

    /** The view called [label], forced ones included; the body's own first view when there is none. */
    fun viewFor(label: String?): BodyView? =
        views.firstOrNull { it.label == label } ?: otherViews.firstOrNull { it.label == label } ?: views.firstOrNull()

    val hasBody: Boolean get() = bytes != null || file != null

    /** 2g — a payload with no text view of its own, so the hex dump leads and search is off. */
    val binary: Boolean get() = views.firstOrNull()?.label == HEX_LABEL

    /** 2f — over the inline limit, so the decoded view became the plain-text one. */
    val fellBackToText: Boolean get() = views.any { it.label == TEXT_LABEL }

    val contentLength: String?
        get() = headers.firstOrNull { it.first.equals("content-length", ignoreCase = true) }
            ?.second?.firstOrNull()

    companion object {
        val LOADING = BodyPayload(null, null, emptyList(), emptyList(), null, loading = true)
    }
}

/**
 * The request/response body screen (1e/1f/2b–2g/2x/3d/3e).
 *
 * It has its own ViewModel rather than sharing the transaction's because everything the screen is —
 * the loaded body, the selected view, the search and where in its matches the user is — has to
 * survive a rotation, and because request and response are two routes that must not share one
 * search. Both are reached through their own nav entry, so both get their own instance.
 */
internal class BodyDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted private val transactionId: Long,
    @Assisted private val type: String,
) : ViewModel() {

    val isRequest: Boolean = type == "request"

    val detail: StateFlow<TransactionDetail?> = repository.getTransactionDetail(transactionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How the body is being looked at — selected view, wrap, search, match cursor. */
    val view = BodyViewState(viewModelScope)

    /** What the decoded views made of the body, the JSON folds and the search over it. */
    val documents = BodyDocuments(viewModelScope)

    /**
     * What identifies one body to load. Deliberately not the whole detail row: a tag added
     * to it would reload the bytes and re-parse the document under the reader.
     */
    private data class BodyKey(
        val ref: String?,
        val oversize: Boolean,
        val contentType: String?,
        val headersJson: String?,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val payload: StateFlow<BodyPayload> = detail
        // Before the row is read there is no body to speak of; loading "nothing" would show it as empty.
        .filterNotNull()
        .map { detail ->
            val request = detail.request
            val response = detail.response
            val size = (if (isRequest) request?.size else response?.size) ?: 0L
            BodyKey(
                ref = if (isRequest) request?.bodyRef else response?.bodyRef,
                // Bodies over the limit never enter memory; the decoded views fall back to text.
                oversize = size > BODY_INLINE_LIMIT,
                contentType = if (isRequest) request?.contentType else response?.contentType,
                headersJson = if (isRequest) request?.headers else response?.headers,
            )
        }
        .distinctUntilChanged()
        .mapLatest { key -> withContext(Dispatchers.IO) { load(key) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BodyPayload.LOADING)

    private fun load(key: BodyKey): BodyPayload {
        val bytes = key.ref?.takeIf { !key.oversize }?.let { repository.getBodyBytes(it) }
        val file = key.ref?.let { repository.getBodyFile(it) }
        // Adaptive pill row: the decoded view first, then Raw and Hex — except for binary payloads,
        // where Hex leads (2g). Over the limit the decoded view becomes 2f's "Text" pill; images
        // still decode straight off the file.
        val views = resolveBodyViews(key.contentType, bytes).map { view ->
            val needsMemory = view.renderer != null && view.renderer !is ImageRenderer
            if (key.oversize && needsMemory) BodyView(TEXT_LABEL, null) else view
        }
        return BodyPayload(
            bytes = bytes,
            file = file,
            views = views,
            headers = HeaderParser.parse(key.headersJson),
            contentType = key.contentType,
        )
    }

    /**
     * Reads the body for the clipboard and hands the text back on the main thread. Read again
     * rather than kept: an oversize body is on screen precisely because it is not in memory.
     */
    fun copyBody(onText: (String) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                val ref = detail.value?.let { if (isRequest) it.request?.bodyRef else it.response?.bodyRef }
                ref?.let { repository.getBodyBytes(it) }?.let { String(it, Charsets.UTF_8) }
            }
            if (text != null) onText(text)
        }
    }

    override fun onCleared() {
        view.close()
    }

    @AssistedFactory
    internal interface Factory {
        fun create(transactionId: Long, type: String): BodyDetailViewModel
    }
}
