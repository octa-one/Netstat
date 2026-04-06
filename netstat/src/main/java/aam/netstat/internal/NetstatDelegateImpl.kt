package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatDelegate
import aam.netstat.api.NetstatInitializer
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.interceptor.NetstatErrorInterceptor
import aam.netstat.internal.interceptor.NetstatInterceptor
import aam.netstat.internal.interceptor.NetstatWebSocket
import aam.netstat.internal.interceptor.NetstatWebSocketListener
import aam.netstat.internal.notification.NetstatNotificationManager
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Interceptor

internal object NetstatDelegateImpl : NetstatDelegate {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var repository: TransactionRepository
        private set
    lateinit var bodyStorage: BodyStorage
        private set
    private lateinit var notificationManager: NetstatNotificationManager

    fun install() {
        NetstatInitializer.install(this)
    }

    override fun onInit() {
        val context = Netstat.appContext
        val db = NetstatDatabase.getInstance(context)
        bodyStorage = BodyStorage(context)
        repository = TransactionRepository(db, bodyStorage)
        notificationManager = NetstatNotificationManager(context, Netstat.config)
        if (Netstat.config.showNotification) {
            notificationManager.createChannel()
            notificationManager.show(0, 0)
        }
    }

    override fun createInterceptor(): Interceptor {
        return createNetworkInterceptor()
    }

    private fun createNetworkInterceptor(): NetstatInterceptor {
        return NetstatInterceptor(
            repository = repository,
            config = Netstat.config,
            scope = scope,
            notificationCallback = notifyCallback(),
        )
    }

    override fun createErrorInterceptor(): Interceptor {
        val networkInterceptor = createNetworkInterceptor()
        return NetstatErrorInterceptor(
            repository = repository,
            config = Netstat.config,
            networkInterceptor = networkInterceptor,
            scope = scope,
            notificationCallback = notifyCallback(),
        )
    }

    override fun configureOkHttp(builder: okhttp3.OkHttpClient.Builder): okhttp3.OkHttpClient.Builder {
        val networkInterceptor = createNetworkInterceptor()
        val errorInterceptor = NetstatErrorInterceptor(
            repository = repository,
            config = Netstat.config,
            networkInterceptor = networkInterceptor,
            scope = scope,
            notificationCallback = notifyCallback(),
        )
        return builder
            .addInterceptor(errorInterceptor)
            .addNetworkInterceptor(networkInterceptor)
    }

    private fun notifyCallback(): suspend (Long, Int) -> Unit = { count, errors ->
        if (Netstat.config.showNotification) {
            notificationManager.show(count.toInt(), errors)
        }
    }

    override fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>) {
        scope.launch {
            repository.saveHttpTransaction(request, response, tags)
            if (Netstat.config.showNotification) {
                notificationManager.show(
                    repository.getTransactionCount(),
                    repository.getErrorCount(),
                )
            }
        }
    }

    override fun getLaunchIntent(context: Context): Intent {
        return Intent(context, aam.netstat.internal.ui.NetstatActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun clearAll() {
        scope.launch {
            repository.clearAll()
            if (Netstat.config.showNotification) {
                notificationManager.show(0, 0)
            }
        }
    }

    override fun wrapWebSocketListener(
        listener: okhttp3.WebSocketListener,
        tags: List<String>,
    ): okhttp3.WebSocketListener {
        return NetstatWebSocketListener(listener, repository, bodyStorage, scope, tags)
    }

    override fun newWebSocket(
        client: okhttp3.OkHttpClient,
        request: okhttp3.Request,
        listener: okhttp3.WebSocketListener,
        tags: List<String>,
    ): okhttp3.WebSocket {
        val netstatListener = NetstatWebSocketListener(listener, repository, bodyStorage, scope, tags)
        val ws = client.newWebSocket(request, netstatListener)
        return NetstatWebSocket(ws, netstatListener)
    }
}
