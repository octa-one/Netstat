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

internal fun exportFactory(): ViewModelProvider.Factory = viewModelFactory {
    initializer { NetstatDelegateImpl.component.exportViewModel() }
}

internal fun transactionDetailFactory(transactionId: Long): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        NetstatDelegateImpl.component.transactionDetailViewModelFactory().create(transactionId)
    }
}

/** [type] is the nav argument: "request" or "response" — each gets its own body screen state. */
internal fun bodyDetailFactory(transactionId: Long, type: String): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        NetstatDelegateImpl.component.bodyDetailViewModelFactory().create(transactionId, type)
    }
}

internal fun webSocketFrameDetailFactory(frameId: Long): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        NetstatDelegateImpl.component.webSocketFrameDetailViewModelFactory().create(frameId)
    }
}

internal fun mocksFactory(): ViewModelProvider.Factory = viewModelFactory {
    initializer { NetstatDelegateImpl.component.mocksViewModel() }
}

/** An existing rule, or a new one: filled in from a captured call, or empty when both are null. */
internal fun mockEditorFactory(ruleId: String?, transactionId: Long?): ViewModelProvider.Factory = viewModelFactory {
    initializer { NetstatDelegateImpl.component.mockEditorViewModelFactory().create(ruleId, transactionId) }
}
