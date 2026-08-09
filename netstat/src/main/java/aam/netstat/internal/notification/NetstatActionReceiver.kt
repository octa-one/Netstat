package aam.netstat.internal.notification

import aam.netstat.api.Netstat
import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.NetstatRuntime
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

internal class NetstatActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // Both the switch and the notification it re-posts come from the graph, so this does
            // nothing before init — where there is no notification to have been tapped anyway.
            "aam.netstat.ACTION_PAUSE" -> if (Netstat.isInitialized) {
                NetstatDelegateImpl.component.captureControl().toggle()
                // Re-post so the action flips between Pause and Resume (design 2o).
                NetstatRuntime.notificationManager().refresh()
            }
            // ACTION_CLEAR is no longer wired to a notification action: clearing is irreversible,
            // so the shade's "Clear" now opens the UI on the 2q confirmation (see
            // NetstatNotificationManager.confirmClearIntent). Kept for anything still broadcasting
            // it explicitly — that path is a deliberate call, not a mis-tap.
            "aam.netstat.ACTION_CLEAR" -> {
                Netstat.clearAll()
            }
        }
    }
}
