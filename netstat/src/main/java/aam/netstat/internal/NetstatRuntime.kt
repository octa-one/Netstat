package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.notification.NetstatNotificationManager
import androidx.annotation.RestrictTo
import kotlinx.coroutines.CoroutineScope

/**
 * Restricted bridge for sibling adapter modules (e.g. `netstat-okhttp`): exposes the core
 * singletons and runtime state they need without widening [Netstat]'s public API or exposing
 * the Dagger component. Everything here requires [Netstat.init] to have been called.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public object NetstatRuntime {

    public val isInitialized: Boolean get() = Netstat.isInitialized

    public val isPaused: Boolean get() = Netstat.isPaused

    public fun currentTags(): List<String> = Netstat.getCurrentTags()

    public fun config(): NetstatConfig = Netstat.config

    public fun repository(): TransactionRepository = NetstatDelegateImpl.component.repository()

    public fun bodyStorage(): BodyStorage = NetstatDelegateImpl.component.bodyStorage()

    public fun ioScope(): CoroutineScope = NetstatDelegateImpl.component.ioScope()

    /** The mock rule for a call, or null. [body] is asked for only when a rule depends on it. */
    public fun findMock(method: String, url: String, contentType: String?, body: () -> ByteArray?): MockRule? =
        NetstatDelegateImpl.component.mocks().find(method, url, contentType, body)

    public fun notificationManager(): NetstatNotificationManager =
        NetstatDelegateImpl.component.notificationManager()
}
