package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.ln

private const val BARS = 5
private const val SLICE_MS = 600L
private const val EASE_MS = 300

/** Entries in one slice that fill a bar; anything past it is just "a lot". */
private const val FULL_SLICE = 50

/** How many entries arrived in each of the last few slices of time, oldest first. */
internal class TrafficSlices(val counts: List<Int> = List(BARS) { 0 }) {
    val isQuiet: Boolean get() = counts.all { it == 0 }

    /** [entries] more in the current slice. */
    fun plus(entries: Int): TrafficSlices = TrafficSlices(counts.dropLast(1) + (counts.last() + entries))

    /** A slice later: the oldest is forgotten and an empty one starts. */
    fun next(): TrafficSlices = TrafficSlices(counts.drop(1) + 0)

    /** Bar heights, 0 to 1. Logarithmic, so one request still shows beside a socket sending hundreds. */
    fun levels(): List<Float> = counts.map { (ln(1f + it) / ln(1f + FULL_SLICE)).coerceAtMost(1f) }
}

/**
 * Turns the newest row id into how many rows arrived since the last one. Ids are never reused
 * (SQLite AUTOINCREMENT), so a delete lowers the value it is given and the next row carries on from
 * the old high mark: that mark is what steps are measured from.
 */
internal class ArrivalCounter {
    private var highest: Long? = null

    fun arrived(newestId: Long): Int {
        val last = highest
        highest = maxOf(last ?: 0L, newestId)
        return when {
            // What was there already.
            last == null || newestId <= last -> 0
            // First seen empty: the ids may start anywhere, after rows cleared earlier.
            last == 0L -> 1
            else -> (newestId - last).coerceAtMost(FULL_SLICE.toLong()).toInt()
        }
    }
}

/**
 * The header's capture indicator: the traffic of the last three seconds as five bars, the newest on
 * the right. All of it, whatever the list is filtered to. Flat and motionless while nothing arrives,
 * grey while capture is [paused]. Never red: beside the error count it would read as a problem.
 *
 * @param newestEntryId rises by one with every row stored, so the step between two values is how
 *   many arrived.
 */
@Composable
internal fun TrafficBars(newestEntryId: Flow<Long>, paused: Boolean, modifier: Modifier = Modifier) {
    var slices by remember { mutableStateOf(TrafficSlices()) }
    LaunchedEffect(newestEntryId) {
        val counter = ArrivalCounter()
        var clock: Job? = null
        newestEntryId.collect { id ->
            val arrived = counter.arrived(id)
            if (arrived > 0) {
                slices = slices.plus(arrived)
                // Runs only until the bars are flat again: a quiet capture costs no frames.
                if (clock?.isActive != true) {
                    clock = launch {
                        while (!slices.isQuiet) {
                            delay(SLICE_MS)
                            slices = slices.next()
                        }
                    }
                }
            }
        }
    }

    val levels = slices.levels().map { animateFloatAsState(it, tween(EASE_MS), label = "traffic bar") }
    val color = if (paused) NetstatColors.TextFaint else NetstatColors.Accent
    Canvas(modifier.size(width = 38.dp, height = 38.dp)) {
        val width = 4.dp.toPx()
        val step = 6.5.dp.toPx()
        val left = (size.width - width - step * (BARS - 1)) / 2
        levels.forEachIndexed { index, level ->
            // Never shorter than wide: a flat bar is a dot, so the glyph is still there when quiet.
            // Grown from the middle, which keeps those dots on the line of the counts beside them.
            val height = width + 20.dp.toPx() * level.value
            drawRoundRect(
                color = color,
                topLeft = Offset(left + step * index, (size.height - height) / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
                alpha = 0.5f + 0.5f * index / (BARS - 1),
            )
        }
    }
}
