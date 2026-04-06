package aam.netstat.internal.ui.detail

import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.data.db.TransactionDetail
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.Flow

internal class TransactionDetailViewModel(private val transactionId: Long) : ViewModel() {

    private val repository = NetstatDelegateImpl.repository

    val detail: Flow<TransactionDetail?> = repository.getTransactionDetail(transactionId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    class Factory(private val transactionId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TransactionDetailViewModel(transactionId) as T
        }
    }
}
