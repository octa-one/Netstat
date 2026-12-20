package aam.netstat.internal

import aam.netstat.api.Netstat
import aam.netstat.api.ConnectionSink
import aam.netstat.api.NetstatDelegate
import aam.netstat.api.NetstatInitializer
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.body.BodyStorage
import aam.netstat.internal.di.DaggerNetstatComponent
import aam.netstat.internal.di.NetstatComponent
import aam.netstat.internal.util.runSuspendCatching
import android.content.Context
import android.content.Intent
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
            component.notificationManager().createChannel()
        }
        val limit = component.storageLimit()
        component.repository().onStored = limit::onStored
        reconcileLastRun()
    }

    /**
     * Cleans up after whatever the previous run of this process was in the middle of.
     *
     * Two things outlive a process that is killed: rows nothing will ever complete (see
     * [aam.netstat.internal.data.TransactionRepository.reconcileInterrupted]) and body files nothing
     * points at (see [aam.netstat.internal.data.body.BodyStorage.pruneOrphans]). Both are only
     * identifiable at startup, before this process has captured anything of its own, and both run
     * on the same coroutine so the prune sees the rows the reconcile just settled.
     */
    private fun reconcileLastRun() {
        val startedAt = System.currentTimeMillis()
        component.ioScope().launch {
            // An inspector must not take its host down over housekeeping.
            runSuspendCatching {
                component.repository().reconcileInterrupted(NetstatSession.runningProcesses(Netstat.appContext))
            }
            // Retention is applied here, once per launch, rather than on a timer: a debug build is
            // restarted far more often than any retention period is long.
            runSuspendCatching { component.repository().deleteOlderThan(Netstat.config.retentionPeriod) }
            runSuspendCatching { component.repository().pruneOrphanBodies(startedAt) }
            component.storageLimit().trim()
            // Last, so the counts are of what is left; earlier launches' rows are still in the list.
            runSuspendCatching { component.notificationManager().update() }
        }
    }

    override fun logTransaction(request: NetstatRequest, response: NetstatResponse, tags: List<String>) {
        component.ioScope().launch {
            // An exchange that cannot be stored is a line missing from a debug tool, not a crash.
            runSuspendCatching {
                component.repository().saveHttpTransaction(request, response, tags)
                component.notificationManager().onCaptured(request, response, failed = false)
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

    override fun openConnection(
        url: String,
        protocol: String,
        requestHeaders: Map<String, List<String>>,
        tags: List<String>,
    ): ConnectionSink {
        val redacted = Netstat.config.redactHeaders
        // Copied here, on the caller's thread: the row is written later, by the recorder's writer,
        // and a list the host goes on changing would be read mid-change there.
        val headers = requestHeaders.mapValues { (name, values) ->
            if (redacted.any { it.equals(name, ignoreCase = true) }) listOf("**") else values.toList()
        }
        val repository = component.repository()
        val recorder = repository.openConnection(url, protocol, headers, tags, component.ioScope())
        return RecorderSink(recorder, repository, redacted)
    }

    override fun clearAll() {
        component.ioScope().launch {
            component.repository().clearAll()
            component.notificationManager().onCleared()
        }
    }
}
