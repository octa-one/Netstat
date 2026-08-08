package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatDelegate
import aam.netstat.api.NetstatInitializer
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.di.DaggerNetstatComponent
import aam.netstat.internal.di.NetstatComponent
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

internal object NetstatDelegateImpl : NetstatDelegate {

    lateinit var component: NetstatComponent
        private set

    fun install() {
        NetstatInitializer.install(this)
    }

    override fun onInit() {
        component = DaggerNetstatComponent.factory()
            .create(Netstat.appContext, Netstat.config)
        if (Netstat.config.showNotification) {
            with(component.notificationManager()) {
                createChannel()
                show(0, 0)
            }
        }
    }

    override fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>) {
        component.ioScope().launch {
            component.repository().saveHttpTransaction(request, response, tags)
            if (Netstat.config.showNotification) {
                component.notificationManager().show(
                    component.repository().getTransactionCount(),
                    component.repository().getErrorCount(),
                )
            }
        }
    }

    override fun writeBody(bytes: ByteArray): String = component.bodyStorage().write(bytes)

    override fun extractBodyPreview(bytes: ByteArray?): String? = BodyStorage.extractPreview(bytes)

    override fun getLaunchIntent(context: Context): Intent {
        return Intent(context, aam.netstat.internal.ui.NetstatActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun clearAll() {
        component.ioScope().launch {
            component.repository().clearAll()
            if (Netstat.config.showNotification) {
                component.notificationManager().show(0, 0)
            }
        }
    }
}
