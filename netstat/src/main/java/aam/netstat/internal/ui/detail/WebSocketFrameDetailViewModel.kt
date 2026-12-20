package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.ui.common.ConnectionWords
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * Where the frame screen stands. "Not loaded yet" and "not there" used to be the same `null`, so a
 * frame cleared while its screen was open — Clear from the notification, the socket deleted —
 * left a spinner that never stopped.
 */
internal sealed interface FrameState {
    data object Loading : FrameState
    data class Present(val frame: WebSocketFrameRecord) : FrameState
    data object Gone : FrameState
}

/** The message screen: a frame, its payload views, and the connection it belongs to. */
internal class WebSocketFrameDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted frameId: Long,
) : ViewModel() {

    /** The frame on screen; [FrameState.Gone] once it has been deleted. */
    val frame: StateFlow<FrameState> = repository.getMessage(frameId)
        .map { f -> if (f == null) FrameState.Gone else FrameState.Present(f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FrameState.Loading)

    /** How this frame's payload is being read — the same state object the body screens use. */
    val view = BodyViewState(viewModelScope)

    /** What the decoded views made of the payload. */
    val documents = BodyDocuments(viewModelScope)

    /**
     * The connection the message belongs to. Asked for once, not on every emission of the frame.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val parent: StateFlow<TransactionDetail?> = frame
        .map { (it as? FrameState.Present)?.frame?.transactionId }
        .distinctUntilChanged()
        // Kept once known: a deleted frame's screen still says what it was.
        .filterNotNull()
        .flatMapLatest { repository.getTransactionDetail(it) }
        .filterNotNull()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How the screen names things; null until the parent is read. */
    val words: StateFlow<ConnectionWords?> = parent
        .filterNotNull()
        .map { it.transaction.protocol }
        .distinctUntilChanged()
        .map(ConnectionWords::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * How many messages the parent has, for the row that opens it — a count, never the messages
     * themselves: a chatty socket holds thousands, re-emitted on every write.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val messageCount: StateFlow<Int?> = parent
        .filterNotNull()
        .map { it.transaction.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> repository.getWebSocketStats(id).map { stats -> stats.sumOf { it.count } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The parent's URL (top-bar subtitle and the subtitle of the row that opens it). */
    val connectionUrl: StateFlow<String?> = parent
        .map { it?.request?.url ?: it?.request?.host }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * The frame's payload, read off the composition. A frame carries no Content-Type, so the views
     * are resolved from its opcode alone — JSON is still detected, because the JSON view also
     * sniffs a leading `{` or `[`.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val payload: StateFlow<BodyPayload> = frame
        .map { state -> (state as? FrameState.Present)?.frame }
        // By id: a frame never changes once written, and its record is re-emitted on every write to
        // the table — a fresh payload array each time, which would never compare equal.
        .distinctUntilChanged { a, b -> a?.id == b?.id }
        .mapLatest { frame ->
            if (frame == null) return@mapLatest BodyPayload.LOADING
            val opcode = frame.opcode
            val ref = frame.payloadRef
            withContext(Dispatchers.IO) {
                // A file, else the bytes kept in the row (small binary), else the preview — which
                // for binary is only a "[binary, 5 B]" placeholder and must never be shown as data.
                val isBinary = opcode.equals("binary", ignoreCase = true)
                val bytes = (ref?.let { repository.getBodyBytes(it) }
                    ?: frame.payload
                    ?: frame.payloadPreview?.takeIf { !isBinary }?.toByteArray())
                    ?.takeIf { it.isNotEmpty() }
                val contentType =
                    if (opcode.equals("binary", ignoreCase = true)) "application/octet-stream" else "text/plain"
                BodyPayload(
                    bytes = bytes,
                    file = ref?.let { repository.getBodyFile(it) },
                    views = resolveBodyViews(contentType, bytes),
                    headers = emptyList(),
                    contentType = contentType,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BodyPayload.LOADING)

    override fun onCleared() {
        view.close()
    }

    @AssistedFactory
    internal interface Factory {
        fun create(frameId: Long): WebSocketFrameDetailViewModel
    }
}
