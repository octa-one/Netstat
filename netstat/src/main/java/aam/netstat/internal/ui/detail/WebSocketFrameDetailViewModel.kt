package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.WebSocketFrameEntity
import androidx.lifecycle.ViewModel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal class WebSocketFrameDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted frameId: Long,
) : ViewModel() {

    val frame: Flow<WebSocketFrameEntity?> = repository.getWebSocketFrame(frameId)

    /**
     * All frames belonging to this frame's parent socket, ordered oldest→newest.
     * Drives the bottom prev/next navigator and the "Connection" row frame count.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val siblingFrames: Flow<List<WebSocketFrameEntity>> = frame.flatMapLatest { f ->
        if (f == null) flowOf(emptyList()) else repository.getWebSocketFrames(f.transactionId)
    }

    /** Parent transaction URL (top-bar subtitle + "Connection" row subtitle). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val connectionUrl: Flow<String?> = frame.flatMapLatest { f ->
        if (f == null) {
            flowOf(null)
        } else {
            repository.getTransactionDetail(f.transactionId).map { it?.request?.url ?: it?.request?.host }
        }
    }

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    @AssistedFactory
    internal interface Factory {
        fun create(frameId: Long): WebSocketFrameDetailViewModel
    }
}
