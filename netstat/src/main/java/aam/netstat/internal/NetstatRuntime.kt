package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.notification.NetstatNotificationManager
import androidx.annotation.RestrictTo
import kotlinx.coroutines.CoroutineScope

/**
 * Restricted bridge for sibling adapter modules (e.g. `netstat-okhttp`): exposes the core
 * singletons and runtime state they need without widening [Netstat]'s public API or exposing
 * the Dagger component. Everything here requires [Netstat.init] to have been called.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object NetstatRuntime {

    val isInitialized: Boolean get() = Netstat.isInitialized

    val isPaused: Boolean get() = Netstat.isPaused

    fun currentTags(): List<String> = Netstat.getCurrentTags()

    fun config(): NetstatConfig = Netstat.config

    fun repository(): TransactionRepository = NetstatDelegateImpl.component.repository()

    fun bodyStorage(): BodyStorage = NetstatDelegateImpl.component.bodyStorage()

    fun ioScope(): CoroutineScope = NetstatDelegateImpl.component.ioScope()

    fun notificationManager(): NetstatNotificationManager =
        NetstatDelegateImpl.component.notificationManager()
}
