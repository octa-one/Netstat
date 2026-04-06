package aam.netstat.internal.ui.detail

import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.data.db.WebSocketFrameEntity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.Flow

internal class WebSocketFrameDetailViewModel(frameId: Long) : ViewModel() {

    private val repository = NetstatDelegateImpl.repository

    val frame: Flow<WebSocketFrameEntity?> = repository.getWebSocketFrame(frameId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    class Factory(private val frameId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WebSocketFrameDetailViewModel(frameId) as T
        }
    }
}
