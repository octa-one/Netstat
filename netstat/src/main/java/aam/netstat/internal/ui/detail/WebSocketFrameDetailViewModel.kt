package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.WebSocketFrameEntity
import androidx.lifecycle.ViewModel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow

internal class WebSocketFrameDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted frameId: Long,
) : ViewModel() {

    val frame: Flow<WebSocketFrameEntity?> = repository.getWebSocketFrame(frameId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    @AssistedFactory
    internal interface Factory {
        fun create(frameId: Long): WebSocketFrameDetailViewModel
    }
}
