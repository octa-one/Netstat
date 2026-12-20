package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuDivider
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatPill
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.PillCheckIcon
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Multi-select status buckets (checkmark = selected). "Failed" maps to the "failed" bucket.
private val STATUS_BUCKETS = listOf("2xx", "3xx", "4xx", "5xx")
private val CONTENT_CHOICES = listOf("JSON" to "json", "XML" to "xml", "Image" to "image", "Text" to "text", "HTML" to "html", "Form" to "form")
private val FRAME_DIRECTIONS = listOf("sent" to "Sent", "received" to "Received")
private val FRAME_TYPE_CHOICES =
    listOf("text" to "Text", "binary" to "Binary", "ping" to "Ping / pong", "close" to "Close")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoreFiltersSheet(
    /** The draft being edited — the ViewModel's, not the list's; the CTA is what applies it. */
    filterState: FilterState,
    onFilterChanged: (FilterState) -> Unit,
    /** What the CTA promises for [filterState], counted by whoever owns the draft. */
    resultCount: Int?,
    /** Offered under Domain. */
    capturedHosts: List<String>,
    onApply: (FilterState) -> Unit,
    onDismiss: () -> Unit,
) {
    // Seeded from the draft, which is what survives a rotation with this sheet open; every edit is
    // pushed straight back, so the two never drift apart.
    var f by remember { mutableStateOf(filterState) }
    LaunchedEffect(f) { onFilterChanged(f) }

    val activeCount = listOf(
        f.statusBuckets.isNotEmpty(), f.statusCodeRange != null, f.methods.isNotEmpty(), f.contentTypes.isNotEmpty(),
        f.host != null, f.minDuration != null, f.minSize != null || f.maxSize != null,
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
                    .background(NetstatColors.AccentFill)
                    .clickable { onApply(f) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Show ${resultCount ?: "…"} results",
                    style = NetstatType.ScreenTitle.copy(fontWeight = FontWeight.SemiBold, color = NetstatColors.OnAccentFill),
                )
            }
        },
    ) {
            // Scrollable body
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .scrollEdge(scroll)
                    .verticalScroll(scroll)
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp),
            ) {
                // Status (multi-select)
                Section("Status") {
                    STATUS_BUCKETS.forEach { bucket ->
                        ChoiceChip(bucket, bucket in f.statusBuckets) {
                            f = f.copy(statusBuckets = f.statusBuckets.toggled(bucket))
                        }
                    }
                    ChoiceChip("Failed", "failed" in f.statusBuckets) {
                        f = f.copy(statusBuckets = f.statusBuckets.toggled("failed"))
                    }
                }

                // Method (multi-select)
                Section("Method") {
                    HTTP_METHODS.forEach { m ->
                        ChoiceChip(m, m in f.methods) { f = f.copy(methods = f.methods.toggled(m)) }
                    }
                }

                // Slower than
                Column(Modifier.padding(bottom = 24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        SectionLabel("Slower than")
                        Spacer(Modifier.weight(1f))
                        Pill(
                            "${f.minDuration ?: 0L} ms",
                            RoleColors(NetstatColors.OnAccentContainer, NetstatColors.AccentContainer),
                            fontSize = 12.sp,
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
                        ChoiceChip(label, key in f.contentTypes) { f = f.copy(contentTypes = f.contentTypes.toggled(key)) }
                    }
                }

                // Frame direction (WebSocket frames — 1g/3i)
                Column(Modifier.padding(bottom = 24.dp)) {
                    SectionLabel("Frame direction")
                    Spacer(Modifier.height(11.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FRAME_DIRECTIONS.forEach { (key, label) ->
                            ChoiceChip(label, f.frameDirection == key) {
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
                            ChoiceChip(label, key in f.frameTypes) {
                                f = f.copy(frameTypes = f.frameTypes.toggled(key))
                            }
                        }
                    }
                }

                // Domain (typed, or picked from what was captured)
                SectionLabel("Domain")
                Spacer(Modifier.height(11.dp))
                HostField(f.host, capturedHosts, onChange = { f = f.copy(host = it) })
                Spacer(Modifier.height(8.dp))
            }
    }
}

/** The host filter: any part of a host typed in, or a captured one picked from the arrow's list. */
@Composable
private fun HostField(host: String?, captured: List<String>, onChange: (String?) -> Unit) {
    var listOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BoxWithConstraints {
        val fieldWidth = maxWidth
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(NetstatShapes.Field)
                .background(NetstatColors.Card)
                .padding(start = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Public, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = host.orEmpty(),
                onValueChange = { onChange(it.ifBlank { null }) },
                singleLine = true,
                textStyle = TextStyle(fontFamily = MonoFamily, fontSize = 13.5.sp, color = NetstatColors.TextPrimary),
                cursorBrush = SolidColor(NetstatColors.Accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (host.isNullOrEmpty()) {
                            Text("api.example.com", style = NetstatType.Value.copy(fontSize = 13.5.sp, color = NetstatColors.TextFaint))
                        }
                        inner()
                    }
                },
            )
            if (captured.isEmpty()) {
                Spacer(Modifier.width(15.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clickable(role = Role.Button) {
                            // The keyboard would leave the list no room.
                            focus.clearFocus()
                            listOpen = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.ExpandMore,
                        contentDescription = "Captured hosts",
                        tint = NetstatColors.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        // As wide as the field: a host broken in two is hard to tell from its neighbours.
        NetstatMenu(
            expanded = listOpen,
            onDismissRequest = { listOpen = false },
            modifier = Modifier.width(fieldWidth),
        ) {
            if (host != null) {
                NetstatMenuItem("Any host", onClick = {
                    listOpen = false
                    onChange(null)
                })
                NetstatMenuDivider()
            }
            captured.forEach { choice ->
                NetstatMenuItem(choice, onClick = {
                    listOpen = false
                    onChange(choice)
                })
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
    // The gesture handlers below are set up once; without this they would keep calling the first
    // onChange, and with it the filter as it was when the sheet opened.
    val currentOnChange by rememberUpdatedState(onChange)
    val update: (Float, Int) -> Unit = { x, width ->
        currentOnChange(((x / width.coerceAtLeast(1)) * maxMs).toLong().coerceIn(0L, maxMs.toLong()))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .padding(horizontal = 7.dp)
            .onSizeChanged { trackWidth = it.width }
            .semantics {
                contentDescription = "Slower than"
                stateDescription = if (value <= 0) "Any duration" else formatDuration(value)
                // 100 ms steps: what a swipe up or down moves it by.
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat().coerceIn(0f, maxMs), 0f..maxMs, steps = 19)
                setProgress { target ->
                    currentOnChange((target / 100f).roundToInt() * 100L)
                    true
                }
            }
            .pointerInput(Unit) {
                coroutineScope {
                    launch { detectTapGestures { offset -> update(offset.x, size.width) } }
                    launch { detectHorizontalDragGestures { change, _ -> update(change.position.x, size.width) } }
                }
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
                ChoiceChip("Sent", selected = false) {}
                ChoiceChip("Received", selected = true) {}
            }
            Spacer(Modifier.height(24.dp))
            SectionLabel("Status")
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("2xx", selected = true) {}
                ChoiceChip("4xx", selected = false) {}
                ChoiceChip("Failed", selected = false) {}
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
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    NetstatPill(
        label = label,
        selected = selected,
        onClick = onClick,
        leadingIcon = if (selected) ({ PillCheckIcon() }) else null,
    )
}
