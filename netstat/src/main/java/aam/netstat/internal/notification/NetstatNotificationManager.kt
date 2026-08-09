package aam.netstat.internal.notification

import aam.netstat.R
import aam.netstat.api.NetstatConfig
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.RestrictTo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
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
class NetstatNotificationManager @Inject internal constructor(
    private val context: Context,
    private val config: NetstatConfig,
    private val captureControl: CaptureControl,
) {
    companion object {
        private const val CHANNEL_ID = "netstat_capture"
        private const val NOTIFICATION_ID = 1988
        private const val ERROR_NOTIFICATION_ID = 1989

        // Accent colors of the design's pulse glyph, desaturated grey while paused.
        private val PULSE_ACCENT = 0xFFC0342B.toInt()
        private val PAUSED_ACCENT = 0xFF9599A2.toInt()
        private val ERROR_ACCENT = 0xFFBA1A1A.toInt()
    }

    private var lastUpdateMs = 0L
    private var lastRequestCount = 0
    private var lastErrorCount = 0
    private var lastHost: String? = null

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
     * Posts (or updates) the status notification. [host] is the host currently being captured —
     * it becomes the subtitle when known; callers that don't track it can omit it.
     */
    @JvmOverloads
    fun show(requestCount: Int, errorCount: Int, host: String? = null) {
        // Debounce: at most once per second
        val now = System.currentTimeMillis()
        if (now - lastUpdateMs < 1000 && requestCount > 0) return
        lastUpdateMs = now
        lastRequestCount = requestCount
        lastErrorCount = errorCount
        if (host != null) lastHost = host
        post()
    }

    /** Re-posts with the last known counts — used after a pause/resume so the action flips. */
    internal fun refresh() {
        post()
    }

    /**
     * The error-only variant of 2o: a separate notification for the latest failing call.
     * [title] is the "500 · POST /api/v2/checkout" line.
     */
    fun showError(title: String) {
        if (!config.errorOnlyNotification) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.netstat_ic_pulse)
            .setColor(ERROR_ACCENT)
            .setContentTitle(title)
            .setContentText("Error-only mode is on")
            .setContentIntent(openIntent())
            .setAutoCancel(true)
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
            append("$lastRequestCount requests")
            if (lastErrorCount > 0) append(" · $lastErrorCount errors")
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
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted on Android 13+
        }
    }

    internal fun dismiss() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
