package aam.netstat.internal.notification

import aam.netstat.api.Netstat
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

internal class NetstatActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "aam.netstat.ACTION_PAUSE" -> {
                Netstat.isPaused = !Netstat.isPaused
            }
            "aam.netstat.ACTION_CLEAR" -> {
                Netstat.clearAll()
            }
        }
    }
}
