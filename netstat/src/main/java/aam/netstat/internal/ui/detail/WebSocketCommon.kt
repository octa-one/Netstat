package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.RATE_TICK_MS
import aam.netstat.internal.data.db.RateTick
import aam.netstat.internal.ui.common.CardRowPadding
import aam.netstat.internal.ui.common.NetstatCardScope
import aam.netstat.internal.ui.common.NetstatSectionCard
import aam.netstat.internal.ui.common.formatConnDuration
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatSpanLabel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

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

/**
 * Whether a close code reports a problem. 1000/1001 are how sockets are meant to end, 1005 is a
 * close that simply carried no code, and 3000–4999 belong to the application: none of those is a
 * fault, and painting them red made every ordinary disconnect read as a failure.
 */
internal fun wsCloseIsAbnormal(code: Int?): Boolean =
    code != null && code !in setOf(1000, 1001, 1005) && code !in 3000..4999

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
 * What to print after a close code: the peer's reason, else the code's meaning. A blank reason is
 * the usual case, not an absent one — OkHttp hands an empty string to a close that gave none — so
 * a plain `?.let` on it printed "1000 · " with nothing after the dot.
 */
internal fun wsCloseMeaning(code: Int, reason: String?): String =
    reason?.takeIf { it.isNotBlank() } ?: wsCloseCodeMeaning(code)

/** "1000 · normal closure", or the bare code when there is nothing to say about it. */
internal fun wsCloseLabel(code: Int, reason: String?): String =
    listOf(code.toString(), wsCloseMeaning(code, reason))
        .filter { it.isNotBlank() }
        .joinToString(" · ")

/**
 * The age of a connection as the screens print it: "3m 12s" while it is open and ticking, and
 * once it has ended the same [formatDuration] the feed and every HTTP duration use ("2.1 s") —
 * otherwise one socket read "2s" here and "2.1 s" on its close row.
 */
internal fun formatConnAge(ms: Long, live: Boolean): String =
    if (live) formatConnDuration(ms) else formatDuration(ms)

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
 * Buckets [ticks] (per-[RATE_TICK_MS] counts, from the database) into [buckets] equal slices of the
 * window ending at [endAt] (at most [WS_RATE_WINDOW_MS] long, never starting before [openedAt]) and
 * normalises them against the busiest bucket. [WsRateSeries.peakPerSecond] is measured on real
 * 1-second buckets, not on the display ones.
 */
internal fun wsFrameRateSeries(
    ticks: List<RateTick>,
    openedAt: Long,
    endAt: Long,
    buckets: Int = 30,
): WsRateSeries {
    val start = maxOf(openedAt, endAt - WS_RATE_WINDOW_MS).coerceAtMost(endAt)
    val span = (endAt - start).coerceAtLeast(1L)
    val counts = IntArray(buckets)
    val perSecond = HashMap<Long, Int>()
    for (tick in ticks) {
        // A tick is the slice [at, at + RATE_TICK_MS): it counts when it overlaps the window, at the
        // window's edge if it straddles it.
        val at = tick.tick * RATE_TICK_MS
        if (at + RATE_TICK_MS <= start || at > endAt) continue
        val idx = (((maxOf(at, start) - start) * buckets) / span).toInt().coerceIn(0, buckets - 1)
        counts[idx] += tick.count
        perSecond.merge(at / 1000L, tick.count, Int::plus)
    }
    val max = counts.maxOrNull() ?: 0
    val bars = counts.map { if (max == 0) 0f else it.toFloat() / max }
    val peak = perSecond.values.maxOrNull() ?: 0
    return WsRateSeries(bars, peak, "${formatSpanLabel(span)} ago")
}

/** Dot of a [WsLifecycleRow]: reached, still pending, or failed. */
internal enum class LifecycleDot { Done, Pending, Failed }

@Composable
@ReadOnlyComposable
private fun LifecycleDot.color(): Color = when (this) {
    LifecycleDot.Done -> NetstatColors.SecureGreen
    LifecycleDot.Pending -> NetstatColors.Outline
    LifecycleDot.Failed -> NetstatColors.Error
}

/**
 * The "Lifecycle" card of 2s/2t: the steps a socket got through, as a list.
 *
 * A section card (4a) rather than a field group: how many steps there are is a runtime fact —
 * a socket still connecting has two, one that failed after the upgrade has four.
 */
@Composable
internal fun WsLifecycleCard(modifier: Modifier = Modifier, rows: NetstatCardScope.() -> Unit) {
    NetstatSectionCard(title = "Lifecycle", modifier = modifier, content = rows)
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
        modifier = Modifier.fillMaxWidth().padding(CardRowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot.color()))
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
                row { WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", "09:41:02") }
                row { WsLifecycleRow(LifecycleDot.Pending, "Waiting for 101 Switching Protocols", "—", muted = true) }
            }
            WsLifecycleCard {
                row { WsLifecycleRow(LifecycleDot.Done, "Upgrade request sent", "09:41:02") }
                row { WsLifecycleRow(LifecycleDot.Failed, "101 Switching Protocols", "never received") }
                row { WsLifecycleRow(LifecycleDot.Failed, "Closed", "09:41:12") }
            }
        }
    }
}

