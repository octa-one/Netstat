package aam.netstat.internal.data

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.util.runSuspendCatching
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the capture under `NetstatConfig.maxStorageSize` while the app runs. Called after every
 * write, it measures at most once per [CHECK_INTERVAL_MS], on a coroutine of its own: a trim must not
 * hold up the capture writes, which run one after another.
 */
@Singleton
internal class StorageLimit @Inject constructor(
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    private val scope: CoroutineScope,
) {
    private val nextCheck = AtomicLong(0L)

    fun onStored() {
        if (config.maxStorageSize == Long.MAX_VALUE) return
        val now = SystemClock.elapsedRealtime()
        val due = nextCheck.get()
        if (now < due || !nextCheck.compareAndSet(due, now + CHECK_INTERVAL_MS)) return
        scope.launch { trim() }
    }

    suspend fun trim() {
        if (config.maxStorageSize == Long.MAX_VALUE) return
        runSuspendCatching { repository.trimStorage(config.maxStorageSize.coerceAtLeast(0L)) }
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 30_000L
    }
}
