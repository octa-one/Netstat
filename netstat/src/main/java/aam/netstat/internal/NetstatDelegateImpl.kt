package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.NetstatDelegate
import aam.netstat.api.NetstatInitializer
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.data.db.NetstatDatabase
import aam.netstat.internal.interceptor.NetstatInterceptor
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
        return NetstatInterceptor(
            repository = repository,
            config = Netstat.config,
            scope = scope,
            notificationCallback = { count, errors ->
                if (Netstat.config.showNotification) {
                    notificationManager.show(count.toInt(), errors)
                }
            },
        )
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
}
