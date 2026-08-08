package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Multi-select status buckets (checkmark = selected). "Failed" maps to the "failed" bucket.
private val STATUS_BUCKETS = listOf("2xx", "3xx", "4xx", "5xx")
private val METHOD_CHOICES = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "WS")
private val CONTENT_CHOICES = listOf("JSON" to "json", "XML" to "xml", "Image" to "image", "Text" to "text", "HTML" to "html", "Form" to "form")

private fun Set<String>.toggle(value: String): Set<String> =
    if (value in this) this - value else this + value

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MoreFiltersSheet(
    filterState: FilterState,
    resultCountFor: suspend (FilterState) -> Int,
    onApply: (FilterState) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var f by remember { mutableStateOf(filterState) }
    var resultCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(f) { resultCount = resultCountFor(f) }

    val activeCount = listOf(
        f.statusBuckets.isNotEmpty(), f.statusCodeRange != null, f.method != null, f.contentType != null,
        f.host != null, f.minDuration != null, f.minSize != null || f.maxSize != null, f.hasError == true,
    ).count { it }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NetstatColors.Screen,
        dragHandle = {
            Box(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(NetstatColors.Outline),
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            // Header (fixed)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            ) {
                Text("Filters", style = NetstatType.Wordmark.copy(fontSize = 21.sp))
                if (activeCount > 0) {
                    Spacer(Modifier.width(9.dp))
                    Text(
                        activeCount.toString(),
                        style = NetstatType.Badge.copy(color = NetstatColors.OnAccentContainer),
                        modifier = Modifier.clip(RoundedShape(8)).background(NetstatColors.AccentContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "Clear all",
                    style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.Accent),
                    modifier = Modifier.clickable { f = FilterState(searchQuery = f.searchQuery) },
                )
            }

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
                            modifier = Modifier.clip(RoundedShape(9)).background(NetstatColors.AccentContainer).padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    Slider(
                        value = (f.minDuration ?: 0L).toFloat().coerceIn(0f, 2000f),
                        onValueChange = { v -> f = f.copy(minDuration = v.toLong().takeIf { it > 0 }) },
                        valueRange = 0f..2000f,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("0", "1s", "2s+").forEach { Text(it, style = NetstatType.Meta.copy(fontSize = 11.sp, color = NetstatColors.TextFaint)) }
                    }
                }

                // Response size (filled fields, values in KB)
                SectionLabel("Response size")
                Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledSizeField("min", f.minSize) { f = f.copy(minSize = it) }
                    Text("—", color = Color(0xFFB4B7C1), fontSize = 14.sp)
                    FilledSizeField("max", f.maxSize) { f = f.copy(maxSize = it) }
                }

                // Content type (Roboto labels)
                Section("Content type") {
                    CONTENT_CHOICES.forEach { (label, key) ->
                        ChoiceChip(label, f.contentType == key, mono = false) { f = f.copy(contentType = if (f.contentType == key) null else key) }
                    }
                }

                // Domain (filled selector)
                SectionLabel("Domain")
                Spacer(Modifier.height(11.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(46.dp).clip(RoundedShape(14)).background(NetstatColors.Card).padding(horizontal = 15.dp),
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

            // Footer (pinned CTA)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFECECF2)))
            Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 22.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedShape(26))
                        .background(NetstatColors.Accent)
                        .clickable { onApply(f) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Show ${resultCount ?: "…"} results",
                        style = NetstatType.ScreenTitle.copy(fontWeight = FontWeight.SemiBold, color = Color.White),
                    )
                }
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

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), style = NetstatType.SectionLabel.copy(letterSpacing = 0.6.sp))
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, mono: Boolean, onClick: () -> Unit) {
    val bg = if (selected) NetstatColors.Accent else NetstatColors.Card
    val fg = if (selected) Color.White else NetstatColors.TextSecondary
    Row(
        modifier = Modifier.height(36.dp).clip(RoundedShape(13)).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = fg,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontFamily = if (mono) MonoFamily else androidx.compose.ui.text.font.FontFamily.Default,
        )
    }
}

@Composable
private fun RowScope.FilledSizeField(hint: String, value: Long?, onChange: (Long?) -> Unit) {
    val text = value?.let { (it / 1024).toString() } ?: ""
    Row(
        modifier = Modifier.weight(1f).height(46.dp).clip(RoundedShape(14)).background(NetstatColors.Card).padding(horizontal = 15.dp),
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

private fun RoundedShape(radius: Int = 14) = RoundedCornerShape(radius.dp)
