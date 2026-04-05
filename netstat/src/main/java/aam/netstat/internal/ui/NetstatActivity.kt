package aam.netstat.internal.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import aam.netstat.internal.ui.navigation.NetstatNavHost
import aam.netstat.internal.ui.theme.NetstatTheme

internal class NetstatActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NetstatTheme {
                NetstatNavHost()
            }
        }
    }
}
