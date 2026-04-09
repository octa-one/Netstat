package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import androidx.lifecycle.ViewModel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow

internal class TransactionDetailViewModel @AssistedInject constructor(
    private val repository: TransactionRepository,
    @Assisted private val transactionId: Long,
) : ViewModel() {

    val detail: Flow<TransactionDetail?> = repository.getTransactionDetail(transactionId)

    fun getBodyFile(ref: String) = repository.getBodyFile(ref)
    fun getBodyBytes(ref: String) = repository.getBodyBytes(ref)

    @AssistedFactory
    internal interface Factory {
        fun create(transactionId: Long): TransactionDetailViewModel
    }
}
