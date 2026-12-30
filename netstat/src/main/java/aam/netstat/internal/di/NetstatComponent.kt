package aam.netstat.internal.di

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.StorageLimit
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.mock.MocksController
import aam.netstat.internal.notification.CaptureControl
import aam.netstat.internal.notification.NetstatNotificationManager
import aam.netstat.internal.ui.detail.BodyDetailViewModel
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.detail.WebSocketFrameDetailViewModel
import aam.netstat.internal.ui.export.ExportViewModel
import aam.netstat.internal.ui.list.TransactionListViewModel
import aam.netstat.internal.ui.mock.MockEditorViewModel
import aam.netstat.internal.ui.mock.MocksViewModel
import android.content.Context
import dagger.BindsInstance
import dagger.Component
import kotlinx.coroutines.CoroutineScope
import javax.inject.Singleton

@Singleton
@Component(modules = [NetstatModule::class])
internal interface NetstatComponent {

    fun context(): Context
    fun config(): NetstatConfig
    fun database(): NetstatDatabase
    fun ioScope(): CoroutineScope
    fun repository(): TransactionRepository
    fun bodyStorage(): BodyStorage
    fun storageLimit(): StorageLimit
    fun notificationManager(): NetstatNotificationManager
    fun captureControl(): CaptureControl
    fun mocks(): MocksController

    fun transactionListViewModel(): TransactionListViewModel
    fun exportViewModel(): ExportViewModel
    fun mocksViewModel(): MocksViewModel
    fun mockEditorViewModelFactory(): MockEditorViewModel.Factory
    fun transactionDetailViewModelFactory(): TransactionDetailViewModel.Factory
    fun bodyDetailViewModelFactory(): BodyDetailViewModel.Factory
    fun webSocketFrameDetailViewModelFactory(): WebSocketFrameDetailViewModel.Factory

    @Component.Factory
    interface Factory {
        fun create(
            @BindsInstance context: Context,
            @BindsInstance config: NetstatConfig,
        ): NetstatComponent
    }
}
