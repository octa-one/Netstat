package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatDelegate
import aam.netstat.api.NetstatInitializer
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.di.DaggerNetstatComponent
import aam.netstat.internal.di.NetstatComponent
import aam.netstat.internal.interceptor.NetstatWebSocket
import aam.netstat.internal.interceptor.NetstatWebSocketListener
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import okhttp3.Interceptor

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

    override fun createInterceptor(): Interceptor = component.networkInterceptor()

    override fun createErrorInterceptor(): Interceptor = component.errorInterceptor()

    override fun configureOkHttp(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        return builder
            .addInterceptor(component.errorInterceptor())
            .addNetworkInterceptor(component.networkInterceptor())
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

    override fun wrapWebSocketListener(
        listener: okhttp3.WebSocketListener,
        tags: List<String>,
    ): okhttp3.WebSocketListener {
        return component.webSocketListenerFactory().create(listener, tags)
    }

    override fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
        tags: List<String>,
    ): okhttp3.WebSocket {
        val netstatListener = component.webSocketListenerFactory().create(listener, tags)
        val ws = client.newWebSocket(request, netstatListener)
        return NetstatWebSocket(ws, netstatListener)
    }
}
