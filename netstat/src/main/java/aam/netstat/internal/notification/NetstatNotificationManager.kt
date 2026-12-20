package aam.netstat.internal.notification

import aam.netstat.R
import aam.netstat.api.NetstatConfig
import aam.netstat.api.NetstatRequest
import aam.netstat.api.NetstatResponse
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.util.runSuspendCatching
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RestrictTo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The capture-status notification of design 2o: the count line is the title, the capture state
 * is the subtitle ("Capturing on api.example.com" / "Capture paused"), and Pause · Clear · Open
 * are quick actions. In error-only mode a second, separate notification announces the latest
 * failing call (`500 · POST /api/v2/checkout`).
 */
@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public class NetstatNotificationManager @Inject internal constructor(
    private val context: Context,
    private val config: NetstatConfig,
    private val captureControl: CaptureControl,
    private val repository: TransactionRepository,
    private val scope: CoroutineScope,
) {
    private companion object {
        private const val CHANNEL_ID = "netstat_capture"
        private const val NOTIFICATION_ID = 1988
        private const val ERROR_NOTIFICATION_ID = 1989
        private const val MIN_INTERVAL_MS = 1000L

        // Accent colors of the design's pulse glyph, desaturated grey while paused.
        private val PULSE_ACCENT = 0xFFC0342B.toInt()
        private val PAUSED_ACCENT = 0xFF9599A2.toInt()
        private val ERROR_ACCENT = 0xFFBA1A1A.toInt()
    }

    private var lastUpdateMs = 0L
    private var lastRequestCount = 0
    private var lastErrorCount = 0
    private var lastHost: String? = null
    private var trailing: Job? = null

    internal fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Netstat Capture",
            config.notificationImportance,
        ).apply {
            description = "Network traffic capture status"
        }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    /**
     * The one call every capture path makes after it has written a row: refreshes the status
     * notification with the stored counts and, in error-only mode, announces the call if it failed.
     * Keeping the decision here is what keeps every adapter, and [aam.netstat.api.Netstat.logTransaction],
     * agreeing on what an error is: a [failed] exchange, or a status of 400 and up — the same rule
     * as the error count.
     *
     * Known limit: a hop that is retried (a 401 answered by an OkHttp `Authenticator`) completes the
     * row first and is announced, even though the call it belongs to then succeeds.
     */
    public suspend fun onCaptured(request: NetstatRequest, response: NetstatResponse?, failed: Boolean) {
        if (!config.showNotification) return
        update()
        val code = response?.code ?: 0
        if (failed || code >= 400) showError(errorTitle(request.method, request.url, code, failed))
    }

    /** Shows what is stored now. */
    internal suspend fun update() {
        if (config.showNotification) show(repository.getTransactionCount(), repository.getErrorCount())
    }

    /** After a clear: zero counts, and the last error announced no longer exists. */
    @Synchronized
    internal fun onCleared() {
        NotificationManagerCompat.from(context).cancel(ERROR_NOTIFICATION_ID)
        trailing?.cancel()
        trailing = null
        if (config.showNotification) show(0, 0)
    }

    /**
     * Posts (or updates) the status notification. [host] is the host currently being captured —
     * it becomes the subtitle when known; callers that don't track it can omit it.
     */
    @Synchronized
    internal fun show(requestCount: Int, errorCount: Int, host: String? = null) {
        // Debounce: at most once per second — except for the first error, which is what reveals the
        // notification in error-only mode and must not wait for the next request to show up.
        val now = System.currentTimeMillis()
        val firstError = lastErrorCount == 0 && errorCount > 0
        val wait = MIN_INTERVAL_MS - (now - lastUpdateMs)
        if (wait in 1..MIN_INTERVAL_MS && requestCount > 0 && !firstError) {
            // The end of a burst is what stays on screen, so it is shown once the second is up —
            // counted again then, since more may have arrived.
            if (trailing == null) {
                trailing = scope.launch {
                    delay(wait)
                    synchronized(this@NetstatNotificationManager) { trailing = null }
                    runSuspendCatching { update() }
                }
            }
            return
        }
        lastUpdateMs = now
        lastRequestCount = requestCount
        lastErrorCount = errorCount
        if (host != null) lastHost = host
        post()
    }

    /** Re-posts with the last known counts — used after a pause/resume so the action flips. */
    @Synchronized
    internal fun refresh() {
        post()
    }

    /**
     * The error-only variant of 2o: a separate notification for the latest failing call.
     * [title] is the "500 · POST /api/v2/checkout" line.
     */
    internal fun showError(title: String) {
        if (!config.errorOnlyNotification) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.netstat_ic_pulse)
            .setColor(ERROR_ACCENT)
            .setContentTitle(title)
            .setContentText("Error-only mode is on")
            .setContentIntent(openIntent())
            .setAutoCancel(true)
            // One slot, replaced by each new failure: a burst of errors updates it, it doesn't ring per call.
            .setOnlyAlertOnce(true)
            .build()
        notify(ERROR_NOTIFICATION_ID, notification)
    }

    private fun post() {
        if (config.errorOnlyNotification && lastErrorCount == 0) {
            dismiss()
            return
        }

        val pauseIntent = broadcast(1, "aam.netstat.ACTION_PAUSE")
        // Clearing is irreversible, and shade actions are trivially mis-tapped: this one opens the
        // app on the 2q confirmation instead of wiping the capture where it stands.
        val clearIntent = confirmClearIntent()

        val title = buildString {
            append(if (lastRequestCount == 1) "1 request" else "$lastRequestCount requests")
            if (lastErrorCount > 0) append(if (lastErrorCount == 1) " · 1 error" else " · $lastErrorCount errors")
        }
        val paused = captureControl.isPaused
        val subtitle = when {
            paused -> "Capture paused"
            lastHost != null -> "Capturing on $lastHost"
            else -> "Capturing"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.netstat_ic_pulse)
            .setColor(if (paused) PAUSED_ACCENT else PULSE_ACCENT)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setContentIntent(openIntent())
            .addAction(0, if (paused) "Resume" else "Pause", pauseIntent)
            .addAction(0, "Clear", clearIntent)
            .addAction(0, "Open", openIntent())
            .build()

        notify(NOTIFICATION_ID, notification)
    }

    private fun openIntent(): PendingIntent {
        val launchIntent = Intent(context, aam.netstat.internal.ui.NetstatActivity::class.java)
        return PendingIntent.getActivity(
            context, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Opens the UI with the clear-all confirmation raised. An activity PendingIntent rather than a
     * broadcast: a receiver started from a notification action cannot launch an activity on
     * Android 12+ (notification trampolines are blocked).
     */
    private fun confirmClearIntent(): PendingIntent {
        val launchIntent = Intent(context, aam.netstat.internal.ui.NetstatActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(aam.netstat.internal.ui.NetstatActivity.EXTRA_CONFIRM_CLEAR_ALL, true)
        return PendingIntent.getActivity(
            context, 2, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun broadcast(requestCode: Int, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, requestCode,
        Intent(action).setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notify(id: Int, notification: android.app.Notification) {
        // Without the runtime grant (Android 13+) the notification is simply not shown — the
        // inspector must never throw into the host app over its own status line.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Revoked between the check and the call.
        }
    }

    internal fun dismiss() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

/**
 * The error notification's title, design 2o: `500 · POST /api/v2/checkout`. A call that never got
 * a status (DNS, timeout, reset) reads `Failed`; one whose body broke after the headers keeps its
 * status but says it failed, so a `200` in the error slot does not read as a success.
 *
 * Only the path is shown: the host is what the status notification already names, and the query
 * is dropped because the shade is no place for the tokens and ids a query string tends to carry —
 * header redaction does not reach it.
 */
internal fun errorTitle(method: String, url: String, code: Int, failed: Boolean): String {
    val status = when {
        code <= 0 -> "Failed"
        failed && code < 400 -> "$code failed"
        else -> code.toString()
    }
    val path = url.replaceFirst(Regex("^[A-Za-z][A-Za-z0-9+.-]*://[^/?#]*"), "")
        .substringBefore('#').substringBefore('?').ifEmpty { "/" }
    return "$status · $method $path"
}
