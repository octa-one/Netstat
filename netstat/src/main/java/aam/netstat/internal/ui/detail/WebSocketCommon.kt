package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.formatSpanLabel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shared pieces of the WebSocket screens (1m connection, 2r analytics, 2s connecting,
 * 2t failed) — lifecycle rows, drill rows, the failure banner, and the pure functions that
 * derive connection state / frame-rate / ping-pong latency from captured frames.
 */

/** The lifecycle states a captured socket can be in. */
internal enum class WsConnState {
    Connecting, Connected, Closed, Failed,

    /** The process died with the socket still open; whatever it did next was never captured. */
    Interrupted;

    /**
     * Whether the socket may still produce frames. Every elapsed clock and LIVE marker keys on this
     * rather than on a list of terminal states, so a state added later cannot leave one ticking.
     */
    val isLive: Boolean get() = this == Connecting || this == Connected
}

/**
 * Connection state from the persisted `transactions.status` — "connecting" / "open" /
 * "closing" / "closed" / "failed" / "interrupted" — falling back to the presence of a close frame
 * when the status is an older/unknown value.
 */
internal fun wsConnState(status: String?, hasCloseFrame: Boolean): WsConnState =
    when (status?.lowercase()) {
        "connecting", "in_progress" -> WsConnState.Connecting
        "failed", "error" -> WsConnState.Failed
        "closing", "closed" -> WsConnState.Closed
        "interrupted" -> WsConnState.Interrupted
        else -> if (hasCloseFrame) WsConnState.Closed else WsConnState.Connected
    }

/** RFC 6455 close-code meaning — spec-defined, like an HTTP reason phrase. Empty when unknown. */
internal fun wsCloseCodeMeaning(code: Int): String = when (code) {
    1000 -> "normal closure"
    1001 -> "going away"
    1002 -> "protocol error"
    1003 -> "unsupported data"
    1005 -> "no status received"
    1006 -> "abnormal closure"
    1007 -> "invalid frame payload data"
    1008 -> "policy violation"
    1009 -> "message too big"
    1010 -> "mandatory extension"
    1011 -> "internal error"
    1012 -> "service restart"
    1013 -> "try again later"
    1014 -> "bad gateway"
    1015 -> "TLS handshake failure"
    else -> ""
}

/**
 * Age of the connection in ms. Ticks once a second while the socket is still open
 * ([endAt] == null) so "opened 09:37:49 · 3m 12s" stays live.
 */
@Composable
internal fun wsElapsedMs(openedAt: Long, endAt: Long?): Long {
    val live = endAt == null
    val now by produceState(initialValue = System.currentTimeMillis(), live) {
        while (live) {
            value = System.currentTimeMillis()
            delay(1_000.milliseconds)
        }
    }
    return ((endAt ?: now) - openedAt).coerceAtLeast(0)
}

// ── Frame rate (2r) ──────────────────────────────────────────────────────────────

/** Window covered by the frame-rate histogram. */
internal const val WS_RATE_WINDOW_MS = 180_000L

/** Bar heights (0..1), the peak frames-per-second, and the label of the window's left edge. */
internal data class WsRateSeries(
    val bars: List<Float>,
    val peakPerSecond: Int,
    val windowLabel: String,
)

/**
 * Buckets [timestamps] into [buckets] equal slices of the window ending at [endAt] (at most
 * [WS_RATE_WINDOW_MS] long, never starting before [openedAt]) and normalises them against the
 * busiest bucket. [peakPerSecond] is measured on real 1-second buckets, not on the display ones.
 */
internal fun wsFrameRateSeries(
    timestamps: List<Long>,
    openedAt: Long,
    endAt: Long,
    buckets: Int = 30,
): WsRateSeries {
    val start = maxOf(openedAt, endAt - WS_RATE_WINDOW_MS).coerceAtMost(endAt)
    val span = (endAt - start).coerceAtLeast(1L)
    val counts = IntArray(buckets)
    val inWindow = timestamps.filter { it in start..endAt }
    inWindow.forEach { ts ->
        val idx = (((ts - start) * buckets) / span).toInt().coerceIn(0, buckets - 1)
        counts[idx]++
    }
    val max = counts.maxOrNull() ?: 0
    val bars = counts.map { if (max == 0) 0f else it.toFloat() / max }
    val peak = inWindow.groupingBy { it / 1000L }.eachCount().values.maxOrNull() ?: 0
    return WsRateSeries(bars, peak, "${formatSpanLabel(span)} ago")
}

/** Dot color of a [WsLifecycleRow]: reached, still pending, or failed. */
internal enum class LifecycleDot(val color: Color) {
    Done(NetstatColors.SecureGreen),
    Pending(NetstatColors.Outline),
    Failed(NetstatColors.Error),
}

/** The "Lifecycle" card of 2s/2t: uppercase label over dot rows spaced 13dp apart. */
@Composable
internal fun WsLifecycleCard(modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
            SectionLabel("Lifecycle")
            rows()
        }
    }
}

/** One lifecycle step: 9dp dot, Roboto 13 label, trailing mono 11.5 time (or "—"). */
@Composable
internal fun WsLifecycleRow(
    dot: LifecycleDot,
    label: String,
    time: String,
    muted: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot.color))
        Text(
            label,
            style = NetstatType.Body.copy(
                color = if (muted) NetstatColors.TextMuted else NetstatColors.TextPrimary,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(time, style = NetstatType.Meta.copy(fontSize = 11.5.sp))
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun WsLifecyclePreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WsLifecycleCard {
                WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", "09:41:02")
                WsLifecycleRow(LifecycleDot.Pending, "Waiting for 101 Switching Protocols", "—", muted = true)
            }
            WsLifecycleCard {
                WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", "09:41:02")
                WsLifecycleRow(LifecycleDot.Failed, "101 Switching Protocols", "never received")
                WsLifecycleRow(LifecycleDot.Failed, "Closed", "09:41:12")
            }
        }
    }
}

