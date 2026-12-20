package aam.netstat.api

import aam.netstat.internal.ui.overlay.NetstatBubble
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset

@Composable
public fun NetstatOverlay(
    enabled: Boolean = true,
    initialPosition: Offset? = null,
    content: @Composable () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (enabled && Netstat.isInitialized) {
            NetstatBubble(initialPosition)
        }
    }
}
