package aam.netstat.internal.notification

import aam.netstat.api.Netstat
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

@Singleton
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class NetstatNotificationManager @Inject internal constructor(
    private val context: Context,
    private val config: NetstatConfig,
) {
    companion object {
        private const val CHANNEL_ID = "netstat_capture"
        private const val NOTIFICATION_ID = 1988
    }

    private var lastUpdateMs = 0L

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

    fun show(requestCount: Int, errorCount: Int) {
        // Debounce: at most once per second
        val now = System.currentTimeMillis()
        if (now - lastUpdateMs < 1000 && requestCount > 0) return
        lastUpdateMs = now

        if (config.errorOnlyNotification && errorCount == 0) {
            dismiss()
            return
        }

        val launchIntent = Intent(context, aam.netstat.internal.ui.NetstatActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val pauseIntent = PendingIntent.getBroadcast(
            context, 1,
            Intent("aam.netstat.ACTION_PAUSE").setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val clearIntent = PendingIntent.getBroadcast(
            context, 2,
            Intent("aam.netstat.ACTION_CLEAR").setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val text = buildString {
            append("$requestCount requests")
            if (errorCount > 0) append(" \u00b7 $errorCount errors")
        }

        val pauseLabel = if (Netstat.isPaused) "Resume" else "Pause"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("Netstat")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .addAction(0, pauseLabel, pauseIntent)
            .addAction(0, "Clear", clearIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted on Android 13+
        }
    }

    internal fun dismiss() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
