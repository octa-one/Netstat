package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.data.db.WebSocketFrameEntity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal class TransactionDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted private val transactionId: Long,
) : ViewModel() {

    val detail: Flow<TransactionDetail?> = repository.getTransactionDetail(transactionId)

    /** Adds a user tag to this transaction (detail-screen "+ Add tag" affordance). */
    fun addTag(tag: String) {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { repository.addTag(transactionId, trimmed) }
    }

    fun removeTag(tag: String) {
        viewModelScope.launch { repository.removeTag(transactionId, tag) }
    }

    /** WebSocket connection aggregates (used by the WebSocket connection screen). */
    val webSocketStats: Flow<List<WebSocketDirectionStats>> = repository.getWebSocketStats(transactionId)
    val webSocketFrames: Flow<List<WebSocketFrameEntity>> = repository.getWebSocketFrames(transactionId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    @AssistedFactory
    internal interface Factory {
        fun create(transactionId: Long): TransactionDetailViewModel
    }
}
