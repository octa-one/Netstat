package aam.netstat.internal.ui.overlay

import aam.netstat.api.Netstat
import aam.netstat.internal.NetstatRuntime
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.StatusRed
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import kotlin.math.roundToInt

@Composable
internal fun BoxScope.NetstatBubble(
    initialPosition: Offset?,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // Through the repository, not its DAO: the bubble lives in the host app's composition, where
    // there is no ViewModel of ours to own this, but that is no reason to reach past the one
    // gateway the rest of the library goes through.
    val repository = remember { NetstatRuntime.repository() }
    val requestCount by repository.observeTransactionCount().collectAsState(initial = 0)
    val errorCount by repository.observeErrorCount().collectAsState(initial = 0)
    val hasErrors = errorCount > 0

    var offsetX by remember { mutableFloatStateOf(initialPosition?.x ?: Float.MAX_VALUE) }
    var offsetY by remember { mutableFloatStateOf(initialPosition?.y ?: Float.MAX_VALUE) }
    var initialized by remember { mutableStateOf(initialPosition != null) }
    var showTooltip by remember { mutableStateOf(false) }

    val bubbleSize = 48.dp
    val counts = (if (requestCount == 1) "1 request" else "$requestCount requests") + when (errorCount) {
        0 -> ""
        1 -> ", 1 error"
        else -> ", $errorCount errors"
    }
    val bubbleSizePx = with(density) { bubbleSize.toPx() }

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .onGloballyPositioned { coordinates ->
                if (!initialized) {
                    val parent = coordinates.parentLayoutCoordinates?.size
                    if (parent != null) {
                        offsetX = parent.width - bubbleSizePx - with(density) { 16.dp.toPx() }
                        offsetY = parent.height - bubbleSizePx - with(density) { 100.dp.toPx() }
                        initialized = true
                    }
                }
            }
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .size(bubbleSize)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(if (hasErrors) StatusRed else MaterialTheme.colorScheme.primary)
            // Raw gestures say nothing to a screen reader, which would find a bare number here.
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "Netstat, $counts"
                onClick(label = "Open Netstat") {
                    Netstat.show(context)
                    true
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offsetX += dragAmount.x
                    offsetY += dragAmount.y
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { Netstat.show(context) },
                    onLongPress = { showTooltip = true },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (requestCount > 99) "99+" else requestCount.toString(),
            style = NetstatType.CardTitle.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            ),
        )
    }

    if (showTooltip) {
        Popup(
            alignment = Alignment.TopStart,
            offset = IntOffset(offsetX.roundToInt(), (offsetY - with(density) { 56.dp.toPx() }).roundToInt()),
            onDismissRequest = { showTooltip = false },
        ) {
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.small)
            ) {
                Text(
                    text = counts,
                    style = NetstatType.BannerSubtitle.copy(
                        lineHeight = 16.sp,
                        letterSpacing = 0.4.sp,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    ),
                    modifier = Modifier.align(Alignment.Center).then(
                        Modifier.background(MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.small)
                    ),
                )
            }
        }
    }
}
