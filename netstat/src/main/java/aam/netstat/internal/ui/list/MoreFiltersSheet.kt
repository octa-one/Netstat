package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.PillCheckIcon
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Multi-select status buckets (checkmark = selected). "Failed" maps to the "failed" bucket.
private val STATUS_BUCKETS = listOf("2xx", "3xx", "4xx", "5xx")
private val METHOD_CHOICES = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "WS")
private val CONTENT_CHOICES = listOf("JSON" to "json", "XML" to "xml", "Image" to "image", "Text" to "text", "HTML" to "html", "Form" to "form")
private val FRAME_DIRECTIONS = listOf("sent" to "Sent", "received" to "Received")
private val FRAME_TYPE_CHOICES =
    listOf("text" to "Text", "binary" to "Binary", "ping" to "Ping / pong", "close" to "Close")

private fun Set<String>.toggle(value: String): Set<String> =
    if (value in this) this - value else this + value

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoreFiltersSheet(
    /** The draft being edited — the ViewModel's, not the list's; the CTA is what applies it. */
    filterState: FilterState,
    onFilterChanged: (FilterState) -> Unit,
    /** What the CTA promises for [filterState], counted by whoever owns the draft. */
    resultCount: Int?,
    onApply: (FilterState) -> Unit,
    onDismiss: () -> Unit,
) {
    // Seeded from the draft, which is what survives a rotation with this sheet open; every edit is
    // pushed straight back, so the two never drift apart.
    var f by remember { mutableStateOf(filterState) }
    LaunchedEffect(f) { onFilterChanged(f) }

    val activeCount = listOf(
        f.statusBuckets.isNotEmpty(), f.statusCodeRange != null, f.method != null, f.contentType != null,
        f.host != null, f.minDuration != null, f.minSize != null || f.maxSize != null, f.hasError == true,
        f.frameDirection != null, f.frameTypes.isNotEmpty(),
    ).count { it }

    NetstatSheet(
        title = "Filters",
        onDismiss = onDismiss,
        badge = activeCount.takeIf { it > 0 }?.toString(),
        titleAction = {
            Text(
                "Clear all",
                style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.Accent),
                modifier = Modifier.clickable { f = FilterState(searchQuery = f.searchQuery) },
            )
        },
        fillHeight = true,
        footer = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NetstatColors.Accent)
                    .clickable { onApply(f) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Show ${resultCount ?: "…"} results",
                    style = NetstatType.ScreenTitle.copy(fontWeight = FontWeight.SemiBold, color = Color.White),
                )
            }
        },
    ) {
            // Scrollable body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp),
            ) {
                // Status (multi-select)
                Section("Status") {
                    STATUS_BUCKETS.forEach { bucket ->
                        ChoiceChip(bucket, bucket in f.statusBuckets, mono = true) {
                            f = f.copy(statusBuckets = f.statusBuckets.toggle(bucket))
                        }
                    }
                    ChoiceChip("Failed", "failed" in f.statusBuckets, mono = false) {
                        f = f.copy(statusBuckets = f.statusBuckets.toggle("failed"))
                    }
                }

                // Method (single-select)
                Section("Method") {
                    METHOD_CHOICES.forEach { m ->
                        ChoiceChip(m, f.method == m, mono = true) { f = f.copy(method = if (f.method == m) null else m) }
                    }
                }

                // Slower than
                Column(Modifier.padding(bottom = 24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        SectionLabel("Slower than")
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${(f.minDuration ?: 0L)} ms",
                            style = NetstatType.BadgeLarge.copy(fontSize = 12.5.sp, color = NetstatColors.OnAccentContainer),
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(NetstatColors.AccentContainer).padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    DurationSlider(
                        value = f.minDuration ?: 0L,
                        onChange = { v -> f = f.copy(minDuration = v.takeIf { it > 0 }) },
                    )
                    Spacer(Modifier.height(9.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        listOf("0", "1s", "2s+").forEach { Text(it, style = NetstatType.Meta.copy(fontSize = 11.sp, color = NetstatColors.TextFaint)) }
                    }
                }

                // Response size (filled fields, values in KB)
                SectionLabel("Response size")
                Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledSizeField("min", f.minSize) { f = f.copy(minSize = it) }
                    Text("—", color = NetstatColors.DotSeparator, fontSize = 14.sp)
                    FilledSizeField("max", f.maxSize) { f = f.copy(maxSize = it) }
                }

                // Content type (Roboto labels)
                Section("Content type") {
                    CONTENT_CHOICES.forEach { (label, key) ->
                        ChoiceChip(label, f.contentType == key, mono = false) { f = f.copy(contentType = if (f.contentType == key) null else key) }
                    }
                }

                // Frame direction (WebSocket frames — 1g/3i)
                Column(Modifier.padding(bottom = 24.dp)) {
                    SectionLabel("Frame direction")
                    Spacer(Modifier.height(11.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FRAME_DIRECTIONS.forEach { (key, label) ->
                            FrameChip(label, f.frameDirection == key) {
                                f = f.copy(frameDirection = if (f.frameDirection == key) null else key)
                            }
                        }
                    }
                }

                // Frame type
                Column(Modifier.padding(bottom = 24.dp)) {
                    SectionLabel("Frame type")
                    Spacer(Modifier.height(11.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FRAME_TYPE_CHOICES.forEach { (key, label) ->
                            FrameChip(label, key in f.frameTypes) {
                                f = f.copy(frameTypes = f.frameTypes.toggle(key))
                            }
                        }
                    }
                }

                // Domain (filled selector)
                SectionLabel("Domain")
                Spacer(Modifier.height(11.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(46.dp).clip(NetstatShapes.Field).background(NetstatColors.Card).padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    val host = f.host ?: ""
                    BasicTextField(
                        value = host,
                        onValueChange = { f = f.copy(host = it.ifBlank { null }) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = MonoFamily, fontSize = 13.5.sp, color = NetstatColors.TextPrimary),
                        cursorBrush = SolidColor(NetstatColors.Accent),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (host.isEmpty()) {
                                    Text("api.example.com", style = NetstatType.Value.copy(fontSize = 13.5.sp, color = NetstatColors.TextFaint))
                                }
                                inner()
                            }
                        },
                    )
                    Icon(Icons.Default.ExpandMore, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(20.dp))

                // Only errors switch
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Only errors", style = NetstatType.CardTitle.copy(fontSize = 13.5.sp))
                        Text("4xx & 5xx and failed requests", style = NetstatType.Caption.copy(fontSize = 11.5.sp, color = NetstatColors.TextMuted))
                    }
                    Switch(
                        checked = f.hasError == true,
                        onCheckedChange = { on -> f = f.copy(hasError = if (on) true else null) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NetstatColors.Accent,
                            checkedBorderColor = NetstatColors.Accent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = NetstatColors.Outline,
                            uncheckedBorderColor = NetstatColors.Outline,
                        ),
                    )
                }
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        SectionLabel(title)
        Spacer(Modifier.height(11.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

/** The 40dp radius-8 chip of the frame direction / frame type sections (1g). */
@Composable
private fun FrameChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(NetstatShapes.Chip)
            .background(if (selected) NetstatColors.Accent else NetstatColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = NetstatType.Chip.copy(
                fontSize = 13.sp,
                color = if (selected) Color.White else NetstatColors.TextSecondary,
            ),
        )
    }
}

/**
 * The design's "slower than" slider (1g): a 6dp track with an accent fill and a 22dp accent
 * thumb ringed in the screen color. Hand-rolled so the thumb matches the doc exactly.
 */
@Composable
private fun DurationSlider(value: Long, onChange: (Long) -> Unit) {
    val maxMs = 2000f
    var trackWidth by remember { mutableStateOf(1) }
    val density = LocalDensity.current
    val fraction = (value / maxMs).coerceIn(0f, 1f)
    val update: (Float, Int) -> Unit = { x, width ->
        onChange(((x / width.coerceAtLeast(1)) * maxMs).toLong().coerceIn(0L, maxMs.toLong()))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .padding(horizontal = 11.dp)
            .onSizeChanged { trackWidth = it.width }
            .pointerInput(Unit) { detectTapGestures { offset -> update(offset.x, size.width) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> update(change.position.x, size.width) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                .background(NetstatColors.DividerStrong),
        )
        Box(
            Modifier.fillMaxWidth(fraction).height(6.dp).clip(RoundedCornerShape(3.dp))
                .background(NetstatColors.Accent),
        )
        val thumbPx = with(density) { 22.dp.toPx() }
        val thumbOffset = with(density) { (((trackWidth - thumbPx).coerceAtLeast(0f)) * fraction).toDp() }
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(NetstatColors.Screen)
                .padding(3.dp)
                .clip(CircleShape)
                .background(NetstatColors.Accent),
        )
    }
}

@Composable
private fun RowScope.FilledSizeField(hint: String, value: Long?, onChange: (Long?) -> Unit) {
    val text = value?.let { (it / 1024).toString() } ?: ""
    Row(
        modifier = Modifier.weight(1f).height(46.dp).clip(NetstatShapes.Field).background(NetstatColors.Card).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { s -> onChange(s.toLongOrNull()?.times(1024)) },
            singleLine = true,
            textStyle = TextStyle(fontFamily = MonoFamily, fontSize = 13.5.sp, color = NetstatColors.TextPrimary),
            cursorBrush = SolidColor(NetstatColors.Accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(hint, style = NetstatType.Value.copy(fontSize = 13.5.sp, color = NetstatColors.TextFaint))
                    }
                    inner()
                }
            },
        )
        Text("KB", style = NetstatType.BannerSubtitle.copy(color = NetstatColors.TextMuted))
    }
}

// --- Previews ---

// ModalBottomSheet can't render in a static preview, so the sheet's own controls are previewed.
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FiltersControlsPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen).padding(20.dp)) {
            SectionLabel("Slower than")
            Spacer(Modifier.height(14.dp))
            DurationSlider(value = 500L, onChange = {})
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("0", "1s", "2s+").forEach {
                    Text(it, style = NetstatType.Meta.copy(fontSize = 11.sp, color = NetstatColors.TextFaint))
                }
            }
            Spacer(Modifier.height(24.dp))
            SectionLabel("Frame direction")
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameChip("Sent", selected = false) {}
                FrameChip("Received", selected = true) {}
            }
            Spacer(Modifier.height(24.dp))
            SectionLabel("Status")
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("2xx", selected = true, mono = true) {}
                ChoiceChip("4xx", selected = false, mono = true) {}
                ChoiceChip("Failed", selected = false, mono = false) {}
            }
        }
    }
}

/**
 * A filter chip of 1g: [NetstatPill] with the selected state's leading check. Kept as a local
 * wrapper — it repeats no styling, it just spares every call site the icon conditional and lets
 * the click stay a trailing lambda.
 */
@Composable
private fun ChoiceChip(label: String, selected: Boolean, mono: Boolean, onClick: () -> Unit) {
    NetstatPill(
        label = label,
        selected = selected,
        onClick = onClick,
        mono = mono,
        leadingIcon = if (selected) ({ PillCheckIcon() }) else null,
    )
}
