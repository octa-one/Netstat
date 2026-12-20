package aam.netstat.internal.ui

import aam.netstat.api.Netstat
import aam.netstat.internal.ui.navigation.NetstatNavHost
import aam.netstat.internal.ui.theme.NetstatTheme
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class NetstatActivity : ComponentActivity() {

    /** True when the notification's Clear action opened us — the list then shows 2q. */
    private var confirmClearAll by mutableStateOf(false)

    /** A filter preset string the launcher handed us — the list opens filtered by it. */
    private var pendingPreset by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Content draws under the navigation bar. The system's contrast scrim is left enforced —
        // it is what keeps three-button navigation legible over a scrolling feed, and the content
        // simply passes beneath it.
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        // Both extras are one-shot instructions about *this* launch. They are read once and struck
        // from the intent, because the intent outlives the Activity: without this a rotation
        // re-entered onCreate, found them still set, and re-opened the clear-all confirmation or
        // re-applied the launch preset over whatever the user had filtered by since.
        confirmClearAll = intent?.getBooleanExtra(EXTRA_CONFIRM_CLEAR_ALL, false) == true
        pendingPreset = intent?.getStringExtra(Netstat.EXTRA_PRESET)
        consumeLaunchExtras()
        setContent {
            NetstatTheme {
                NetstatNavHost(
                    requestClearAll = confirmClearAll,
                    onClearAllRequestHandled = { confirmClearAll = false },
                    launchPreset = pendingPreset,
                    onLaunchPresetHandled = { pendingPreset = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_CONFIRM_CLEAR_ALL, false)) confirmClearAll = true
        intent.getStringExtra(Netstat.EXTRA_PRESET)?.let { pendingPreset = it }
        consumeLaunchExtras()
    }

    private fun consumeLaunchExtras() {
        intent?.removeExtra(EXTRA_CONFIRM_CLEAR_ALL)
        intent?.removeExtra(Netstat.EXTRA_PRESET)
    }

    companion object {
        /** Set by the notification's Clear action so the wipe is confirmed in-app (2o → 2q). */
        const val EXTRA_CONFIRM_CLEAR_ALL = "aam.netstat.extra.CONFIRM_CLEAR_ALL"
    }
}
