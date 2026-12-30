package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.ConnectionPhase
import aam.netstat.internal.data.db.TransactionTimingEntity
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.TimingColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A phase that has a real measurement. */
private class TimingPhase(val label: String, val ms: Long, val color: Color)

/** The phases a call goes through, in order. REQUEST has no duration of its own, so it is not here. */
private val PHASE_ORDER = listOf(
    ConnectionPhase.DNS, ConnectionPhase.TCP, ConnectionPhase.TLS,
    ConnectionPhase.TTFB, ConnectionPhase.TRANSFER,
)

/** The time all measured phases took together. */
internal fun TransactionTimingEntity.measuredMs(): Long = PHASE_ORDER.sumOf { msFor(it) ?: 0L }

@Composable
@ReadOnlyComposable
private fun TransactionTimingEntity.measuredPhases(): List<TimingPhase> = buildList {
    for (phase in PHASE_ORDER) msFor(phase)?.let { add(TimingPhase(phaseFullLabel(phase), it, phase.color())) }
}

@Composable
@ReadOnlyComposable
private fun ConnectionPhase.color(): Color = when (this) {
    ConnectionPhase.DNS -> TimingColors.Dns
    ConnectionPhase.TCP -> TimingColors.Tcp
    ConnectionPhase.TLS -> TimingColors.Tls
    ConnectionPhase.REQUEST, ConnectionPhase.TTFB -> TimingColors.Ttfb
    ConnectionPhase.TRANSFER -> TimingColors.Transfer
}

/** Every measured phase; [totalMs] is the call's own duration, the phases' sum when it has none. */
@Composable
internal fun TimingBreakdownCard(timing: TransactionTimingEntity, totalMs: Long?) {
    val phases = timing.measuredPhases()
    if (phases.isEmpty()) return
    TimingCard(
        title = "Timing breakdown",
        note = "${totalMs ?: timing.measuredMs()} ms",
        noteStyle = NetstatType.Value.copy(fontWeight = FontWeight.Bold),
        bar = { phases.forEach { PhaseSegment(it) } },
    ) {
        phases.forEach { TimingRow(it.color, it.label, "${it.ms} ms") }
    }
}

/**
 * 3b timing card: the phases that already completed, then a striped segment for the one still
 * running. Phase rows only appear once a real measurement exists — while the adapter has not
 * persisted any timing yet the card is just the striped bar and the "in progress" legend row.
 *
 * [interrupted] says the call is not running any more: the phases that did complete are still
 * measurements, but the striped tail is where the capture ended rather than something to wait for.
 * The stripes stay — they mean "unmeasured" either way — and only the words change, because a card
 * that says "waiting…" about a call from a process that is gone is the ticking-clock bug in
 * another shape.
 */
@Composable
internal fun InFlightTimingCard(timing: TransactionTimingEntity?, interrupted: Boolean = false) {
    val done = timing?.measuredPhases().orEmpty()
    val doneMs = done.sumOf { it.ms }.coerceAtLeast(1L)
    val stripeWidth = with(LocalDensity.current) { 12.dp.toPx() }
    val stripes = Brush.linearGradient(
        colorStops = arrayOf(
            0f to NetstatColors.Outline,
            0.5f to NetstatColors.Outline,
            0.5f to NetstatColors.Stripe,
            1f to NetstatColors.Stripe,
        ),
        start = Offset.Zero,
        end = Offset(stripeWidth, 0f),
        tileMode = TileMode.Repeated,
    )

    TimingCard(
        title = "Timing breakdown",
        note = if (interrupted) "incomplete" else "waiting…",
        noteStyle = NetstatType.Meta.copy(fontSize = 11.5.sp),
        bar = {
            done.forEach { PhaseSegment(it) }
            // The running phase has no measurement yet — give it half the bar next to what's done.
            Box(Modifier.fillMaxHeight().weight(doneMs.toFloat()).background(stripes))
        },
    ) {
        done.forEach { TimingRow(it.color, it.label, "${it.ms} ms") }
        TimingRow(
            NetstatColors.Outline,
            inFlightPhaseLabel(done),
            if (interrupted) "never measured" else "in progress",
            valueColor = NetstatColors.TextMuted,
        )
    }
}

/** The phase the call is sitting in: the first one after everything already measured. */
private fun inFlightPhaseLabel(done: List<TimingPhase>): String =
    phaseFullLabel(
        when (done.size) {
            0 -> ConnectionPhase.DNS
            1 -> ConnectionPhase.TCP
            2 -> ConnectionPhase.TLS
            3 -> ConnectionPhase.TTFB
            else -> ConnectionPhase.TRANSFER
        },
    )

/** What a failed call got to: the phases it finished, the one it stopped at, the ones it never reached. */
@Composable
internal fun FailedTimingCard(timing: TransactionTimingEntity, failedPhase: ConnectionPhase) {
    // A phase was reached iff it has a measured duration — chronological position can't tell,
    // because pooled connections skip DNS/TCP/TLS entirely.
    val (reached, notReached) = PHASE_ORDER.filter { it != failedPhase }.partition { timing.msFor(it) != null }
    val reachedFraction = ((reached.size + 1).toFloat() / PHASE_ORDER.size).coerceIn(0.15f, 1f)

    TimingCard(
        title = "Timing",
        note = "stopped at ${phaseShortLabel(failedPhase).replaceFirstChar { it.uppercase() }}",
        noteStyle = NetstatType.Chip.copy(color = NetstatColors.Error),
        bar = {
            Box(Modifier.fillMaxHeight().weight(reachedFraction).background(NetstatColors.BadgeDot))
            Box(Modifier.fillMaxHeight().weight((1f - reachedFraction).coerceAtLeast(0.001f)))
        },
    ) {
        if (reached.isNotEmpty()) {
            TimingRow(NetstatColors.BadgeDot, reached.joinToString(" · ") { phaseShortLabel(it) }, "reached")
        }
        TimingRow(NetstatColors.Error, phaseFullLabel(failedPhase), "failed", valueColor = NetstatColors.Error)
        if (notReached.isNotEmpty()) {
            TimingRow(
                TimingColors.Inactive,
                notReached.joinToString(" · ") { phaseShortLabel(it) },
                "not reached",
                labelColor = NetstatColors.TextFaint,
                valueColor = NetstatColors.TextFaint,
            )
        }
    }
}

/** What the three timing cards share: a title with a note, one bar, and a legend row per phase. */
@Composable
private fun TimingCard(
    title: String,
    note: String,
    noteStyle: TextStyle,
    bar: @Composable RowScope.() -> Unit,
    rows: @Composable ColumnScope.() -> Unit,
) {
    NetstatCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = NetstatType.CardTitle)
            Text(note, style = noteStyle)
        }
        Spacer(Modifier.height(13.dp))
        Row(
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(TimingColors.Track),
            content = bar,
        )
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp), content = rows)
    }
}

@Composable
private fun RowScope.PhaseSegment(phase: TimingPhase) {
    Box(Modifier.fillMaxHeight().weight(phase.ms.coerceAtLeast(1L).toFloat()).background(phase.color))
}

@Composable
private fun TimingRow(
    color: Color,
    label: String,
    value: String,
    labelColor: Color = NetstatColors.TextSecondary,
    valueColor: Color = NetstatColors.TextSecondary,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(9.dp))
        Text(label, style = NetstatType.Body.copy(fontSize = 12.5.sp, color = labelColor))
        Spacer(Modifier.weight(1f))
        Text(value, style = NetstatType.Value.copy(fontSize = 12.5.sp, color = valueColor))
    }
}

private fun phaseFullLabel(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DNS -> "DNS lookup"
    ConnectionPhase.TCP -> "TCP connect"
    ConnectionPhase.TLS -> "TLS handshake"
    ConnectionPhase.REQUEST -> "Sending request"
    ConnectionPhase.TTFB -> "Waiting (TTFB)"
    ConnectionPhase.TRANSFER -> "Content transfer"
}

private fun phaseShortLabel(phase: ConnectionPhase): String = when (phase) {
    ConnectionPhase.DNS -> "DNS"
    ConnectionPhase.TCP -> "TCP"
    ConnectionPhase.TLS -> "TLS"
    ConnectionPhase.REQUEST -> "request"
    ConnectionPhase.TTFB -> "TTFB"
    ConnectionPhase.TRANSFER -> "transfer"
}

/** Measured duration for [phase], or null if the phase never completed (skipped or failed). */
private fun TransactionTimingEntity.msFor(phase: ConnectionPhase): Long? = when (phase) {
    ConnectionPhase.DNS -> dnsMs
    ConnectionPhase.TCP -> tcpMs
    ConnectionPhase.TLS -> tlsMs
    ConnectionPhase.REQUEST -> null
    ConnectionPhase.TTFB -> ttfbMs
    ConnectionPhase.TRANSFER -> transferMs
}

// --- Previews ---

/** The same phases, on a call whose process died in TTFB — same bar, nothing still coming. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun InterruptedTimingPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StateBanner(
                tone = BannerTone.Warning,
                title = "Interrupted",
                subtitle = "The app closed while this was still running — capture ends here.",
                icon = Icons.Outlined.StopCircle,
            )
            InFlightTimingCard(
                TransactionTimingEntity(transactionId = 7L, dnsMs = 12, tcpMs = 8, tlsMs = 24),
                interrupted = true,
            )
        }
    }
}
