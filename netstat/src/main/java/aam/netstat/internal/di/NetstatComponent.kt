package aam.netstat.internal.di

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.notification.NetstatNotificationManager
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.detail.WebSocketFrameDetailViewModel
import aam.netstat.internal.ui.list.TransactionListViewModel
import android.content.Context
import com.squareup.moshi.Moshi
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
    fun moshi(): Moshi
    fun repository(): TransactionRepository
    fun bodyStorage(): BodyStorage
    fun notificationManager(): NetstatNotificationManager

    fun transactionListViewModel(): TransactionListViewModel
    fun transactionDetailViewModelFactory(): TransactionDetailViewModel.Factory
    fun webSocketFrameDetailViewModelFactory(): WebSocketFrameDetailViewModel.Factory

    @Component.Factory
    interface Factory {
        fun create(
            @BindsInstance context: Context,
            @BindsInstance config: NetstatConfig,
        ): NetstatComponent
    }
}
