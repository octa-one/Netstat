package aam.netstat.internal

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Process
import kotlin.random.Random

/**
 * Identifies one run of the process that captures.
 *
 * Everything that finishes a row — an interceptor's completion write, a WebSocket's close callback
 * — lives in memory. When the process dies, whatever it was holding open stays
 * open in the database forever: an HTTP row at "in_progress", a socket at "open", both still rendering as live traffic on the next launch.
 *
 * Each row is stamped with this run's [id] and its [processName], and
 * `TransactionRepository.reconcileInterrupted` closes at startup the rows whose run is over. A
 * different id alone does not say that: `Netstat.init` runs in every process of a multi-process
 * app, and a second process starting must not terminate the rows the first is still writing. What
 * does say it is the process — Android runs one instance per process name, so a row stamped with
 * this process's name and another id was left by a previous instance, and a row whose process is
 * not running at all was left by a dead one. A row of another process that is running is in
 * flight, and is left alone.
 */
internal object NetstatSession {
    /** New on every process start; never persisted, so a stale row can never carry it. */
    val id: Long = Random.nextLong()

    /** This process's name — the app's package for the main one, `package:suffix` for the others. */
    val processName: String = Application.getProcessName()

    /**
     * Names of this app's processes that are running now. On API 28+ the system reports only the
     * caller's own; the uid check makes that explicit. Empty when it cannot tell, which treats every
     * other process as gone — the behaviour from before processes were told apart.
     */
    fun runningProcesses(context: Context): Set<String> {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return emptySet()
        val uid = Process.myUid()
        return runCatching {
            manager.runningAppProcesses.orEmpty().filter { it.uid == uid }.map { it.processName }.toSet()
        }.getOrDefault(emptySet())
    }
}
