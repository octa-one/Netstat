package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.WebSocketFrameRecord
import aam.netstat.internal.ui.detail.json.JsonDocumentState
import aam.netstat.internal.ui.detail.renderers.resolveBodyViews
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext

internal class WebSocketFrameDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted frameId: Long,
) : ViewModel() {

    val frame: Flow<WebSocketFrameRecord?> = repository.getWebSocketFrame(frameId)

    /** How this frame's payload is being read — the same state object the body screens use. */
    val view = BodyViewState(viewModelScope)

    /** The parsed JSON document behind the payload's tree view, when it is JSON. */
    val json = JsonDocumentState(viewModelScope)

    /**
     * All frames belonging to this frame's parent socket, ordered oldest→newest.
     * Drives the bottom prev/next navigator and the "Connection" row frame count.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val siblingFrames: Flow<List<WebSocketFrameRecord>> = frame.transformLatest { f ->
        if (f == null) {
            emit(emptyList())
        } else {
            emitAll(repository.getWebSocketFrames(f.transactionId))
        }
    }

    /** Parent transaction URL (top-bar subtitle + "Connection" row subtitle). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val connectionUrl: Flow<String?> = frame.transformLatest { f ->
        if (f == null) {
            emit(null)
        } else {
            emitAll(
                repository.getTransactionDetail(f.transactionId)
                    .map { it?.request?.url ?: it?.request?.host }
            )
        }
    }

    /**
     * The frame's payload, read off the composition. A frame carries no Content-Type, so the views
     * are resolved from its opcode alone — JSON is still detected, because the JSON view also
     * sniffs a leading `{` or `[`.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val payload: StateFlow<BodyPayload> = frame
        .map { f -> f?.let { Triple(it.payloadRef, it.payloadPreview, it.opcode) } }
        .distinctUntilChanged()
        .mapLatest { key ->
            if (key == null) return@mapLatest BodyPayload.LOADING
            val (ref, preview, opcode) = key
            withContext(Dispatchers.IO) {
                val bytes = (ref?.let { repository.getBodyBytes(it) } ?: preview?.toByteArray())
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
