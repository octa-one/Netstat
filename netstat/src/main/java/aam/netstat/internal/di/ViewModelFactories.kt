package aam.netstat.internal.di

import aam.netstat.internal.NetstatDelegateImpl
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * Adapters from Dagger `@AssistedFactory` outputs to Android `ViewModelProvider.Factory`.
 * Compose `viewModel()` can't constructor-inject, so these thin wrappers pull the concrete
 * ViewModel from the graph at the UI boundary — the single anchor point remains
 * [NetstatDelegateImpl.component].
 */

internal fun transactionListFactory(): ViewModelProvider.Factory = viewModelFactory {
    initializer { NetstatDelegateImpl.component.transactionListViewModel() }
}

internal fun transactionDetailFactory(transactionId: Long): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        NetstatDelegateImpl.component.transactionDetailViewModelFactory().create(transactionId)
    }
}

internal fun webSocketFrameDetailFactory(frameId: Long): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        NetstatDelegateImpl.component.webSocketFrameDetailViewModelFactory().create(frameId)
    }
}
