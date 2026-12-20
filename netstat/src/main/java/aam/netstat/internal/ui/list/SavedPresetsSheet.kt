package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.CardActionPadding
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.NetstatScreenSection
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.NetstatSnackbar
import aam.netstat.internal.ui.common.NetstatSnackbarHost
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.netstatCardSurface
import aam.netstat.internal.ui.common.rememberNetstatSnackbarState
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.onFill
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * The "Saved" sheet of design 2n: persisted filter presets with their human-readable filter
 * descriptor and a live match count, the active preset highlighted, plus the dashed
 * "Save current filters as preset" CTA — the only place presets can be created.
 *
 * Deleting a preset takes effect immediately and offers Undo on a snackbar hosted inside the
 * sheet (2k); after it auto-dismisses the delete is final.
 *
 * The design's second half ("Bookmarked" calls) is intentionally absent: bookmarks were cut.
 */
@Composable
internal fun SavedPresetsSheet(
    presets: List<SavedPreset>,
    /** Presets the host app shipped in its config — applied and shared like any other, never edited. */
    builtIns: List<SavedPreset>,
    activeFilter: FilterState,
    countFor: suspend (FilterState) -> Int,
    onApply: (FilterState) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRestore: (SavedPreset) -> Unit,
    onDismiss: () -> Unit,
    /** Hands a preset to the 3n share sheet — the only way one leaves the device. */
    onShare: (SavedPreset) -> Unit = {},
    /** Opens the 3o import sheet; the two live on the same sheet because they are one round trip. */
    onImport: () -> Unit = {},
) {
    var namingPreset by remember { mutableStateOf(false) }
    val snackbar = rememberNetstatSnackbarState()
    // The preset the visible Undo would bring back, held explicitly rather than read off the
    // snackbar: deleting a second preset replaces both, so Undo can never resurrect the first.
    var pendingUndo by remember { mutableStateOf<SavedPreset?>(null) }

    // Once the snackbar is gone (timed out, swiped away, or the Undo was taken) the delete is final.
    LaunchedEffect(snackbar.current) {
        if (snackbar.current == null) pendingUndo = null
    }

    val deleteWithUndo: (SavedPreset) -> Unit = { preset ->
        onDelete(preset.first)
        pendingUndo = preset
        snackbar.show(
            message = "Preset “${preset.first}” deleted",
            actionLabel = "Undo",
            showCheck = false,
            onAction = { pendingUndo?.let(onRestore) },
        )
    }

    NetstatSheet(
        title = "Saved",
        onDismiss = onDismiss,
        titleAction = {
            Text(
                "Import",
                style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.Accent),
                modifier = Modifier.clickable(onClick = onImport),
            )
        },
    ) {
        Box(Modifier.fillMaxWidth()) {
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollEdge(scroll)
                    .verticalScroll(scroll)
                    .padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            ) {
                NetstatScreenSection("Saved presets", count = presets.size.takeIf { it > 0 }) {}
                presets.forEach { (name, filter) ->
                    PresetRow(
                        name = name,
                        filter = filter,
                        active = filter.matchesIgnoringQuery(activeFilter),
                        countFor = countFor,
                        onClick = { onApply(filter.copy(searchQuery = activeFilter.searchQuery)) },
                        onShare = { onShare(name to filter) },
                        onDelete = { deleteWithUndo(name to filter) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (presets.isEmpty()) {
                    Text(
                        "No presets yet — save the filters you keep coming back to.",
                        style = NetstatType.Body.copy(fontSize = 12.5.sp, color = NetstatColors.TextMuted),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                SavePresetCta(onClick = { namingPreset = true })

                // Kept in their own section rather than merged in: these came with the app, and a
                // row the user cannot delete has to be visibly not theirs.
                if (builtIns.isNotEmpty()) {
                    Text(
                        "From this app".uppercase(),
                        style = NetstatType.SectionLabel,
                        modifier = Modifier.padding(top = 22.dp, bottom = 11.dp),
                    )
                    builtIns.forEach { (name, filter) ->
                        PresetRow(
                            name = name,
                            filter = filter,
                            active = filter.matchesIgnoringQuery(activeFilter),
                            countFor = countFor,
                            onClick = { onApply(filter.copy(searchQuery = activeFilter.searchQuery)) },
                            onShare = { onShare(name to filter) },
                            builtIn = true,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            // ModalBottomSheet owns its own window, so a host placed in its content draws above the
            // sheet surface — the list screen's host would sit behind it (2k anatomy, 16dp inset).
            NetstatSnackbarHost(
                state = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )
        }
    }

    if (namingPreset) {
        PresetNameDialog(
            descriptor = activeFilter.describe(),
            takenNames = (presets + builtIns).mapTo(mutableSetOf()) { it.first },
            onConfirm = { name -> onSave(name); namingPreset = false },
            onDismiss = { namingPreset = false },
        )
    }
}

/** Funnel glyph · name over its filter descriptor · live match count · share · delete (2n/3n). */
@Composable
private fun PresetRow(
    name: String,
    filter: FilterState,
    active: Boolean,
    countFor: suspend (FilterState) -> Int,
    onClick: () -> Unit,
    onDelete: () -> Unit = {},
    onShare: () -> Unit = {},
    /**
     * Shipped in the app's `NetstatConfig`. Marked, and missing the trash — a row that silently
     * refused to delete would read as a broken button.
     */
    builtIn: Boolean = false,
) {
    val count by produceState<Int?>(null, filter) { value = countFor(filter) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .netstatCardSurface(if (active) NetstatColors.AccentContainer else NetstatColors.Card)
            .clickable(onClick = onClick)
            .padding(CardActionPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Still a funnel: it is a filter first, and where it came from is what the badge says.
        Icon(
            if (builtIn) Icons.Default.Inventory2 else Icons.Default.FilterAlt,
            contentDescription = null,
            tint = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextSecondary,
            modifier = Modifier.size(19.dp),
        )
        Column(Modifier.weight(1f)) {
            // The badge goes under a name it does not fit beside, rather than cutting it.
            FlowRow(
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(name, style = NetstatType.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (builtIn) Pill("built-in", RolePalette.Muted)
            }
            Text(
                filter.describe(),
                style = NetstatType.Meta.copy(fontSize = 11.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        count?.let { Pill(it.toString()) }
        // Both actions sit at 34dp rather than the shared 40dp default: three affordances plus the
        // count chip on one row would otherwise squeeze the name past legibility on a small screen.
        CopyIconButton(
            contentDescription = "Share preset",
            onClick = onShare,
            icon = Icons.Default.Share,
            iconSize = 17.dp,
            targetSize = 34.dp,
        )
        if (!builtIn) {
            CopyIconButton(
                contentDescription = "Delete preset",
                onClick = onDelete,
                icon = Icons.Default.Delete,
                iconSize = 17.dp,
                targetSize = 34.dp,
            )
        }
    }
}

/** Dashed accent row that opens the name dialog — presets are created only from here. */
@Composable
private fun SavePresetCta(onClick: () -> Unit) {
    val outline = NetstatColors.Outline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    color = outline,
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f)),
                    ),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
            }
            .clip(NetstatShapes.Card)
            .clickable(onClick = onClick)
            .padding(CardActionPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            Icons.Default.Add,
            contentDescription = null,
            tint = NetstatColors.Accent,
            modifier = Modifier.size(18.dp),
        )
        Text(
            "Save current filters as preset",
            style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.Accent),
        )
    }
}

/**
 * Name prompt for a new preset, showing what will be stored. Shared with the import sheet, which
 * needs it whenever the string it was given carries no `name=` — or one that is already taken.
 *
 * [takenNames] is refused rather than overwritten. A preset is reached for by name; quietly
 * replacing the filters behind one someone already uses is the one outcome nobody asked for, and it
 * is invisible until the list shows the wrong rows.
 */
@Composable
internal fun PresetNameDialog(
    descriptor: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initialName: String = "",
    takenNames: Set<String> = emptySet(),
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val taken = takenNames.reserves(name)
    val canSave = name.isNotBlank() && !taken
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(NetstatColors.SurfaceHigh)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Save preset", style = NetstatType.Wordmark.copy(fontSize = 21.sp))
            Text(
                descriptor,
                style = NetstatType.Meta.copy(fontSize = 12.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(NetstatShapes.Field)
                    .background(NetstatColors.Card)
                    .then(if (taken) Modifier.border(1.dp, NetstatColors.Error, NetstatShapes.Field) else Modifier)
                    .padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = MonoFamily,
                        fontSize = 13.5.sp,
                        color = NetstatColors.TextPrimary,
                    ),
                    cursorBrush = SolidColor(if (taken) NetstatColors.Error else NetstatColors.Accent),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (name.isEmpty()) {
                                Text(
                                    "Checkout debugging",
                                    style = NetstatType.Value.copy(fontSize = 13.5.sp, color = NetstatColors.TextFaint),
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            if (taken) {
                Text(
                    "“${name.trim()}” is already taken. Pick another name, or delete that preset first.",
                    style = NetstatType.Body.copy(fontSize = 12.sp, lineHeight = 17.sp, color = NetstatColors.Error),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancel", style = NetstatType.ScreenTitle.copy(fontSize = 14.sp, color = NetstatColors.Accent))
                }
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (canSave) NetstatColors.AccentFill else NetstatColors.Outline)
                        .clickable(enabled = canSave) { onConfirm(name) }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Save",
                        style = NetstatType.ScreenTitle.copy(
                            fontSize = 14.sp,
                            color = if (canSave) NetstatColors.OnAccentFill else onFill(NetstatColors.Outline),
                        ),
                    )
                }
            }
        }
    }
}

/** Two filters are "the same preset" when everything but the free-text query matches. */
private fun FilterState.matchesIgnoringQuery(other: FilterState): Boolean =
    copy(searchQuery = null) == other.copy(searchQuery = null)

// --- Previews ---

// ModalBottomSheet can't render in a static preview, so the sheet's rows are previewed inline.
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SavedPresetsPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Saved presets".uppercase(), style = NetstatType.SectionLabel)
            PresetRow(
                name = "Checkout debugging",
                filter = FilterState(methods = setOf("POST"), statusBuckets = setOf("4xx", "5xx"), includeTags = setOf("checkout")),
                active = true,
                countFor = { 19 },
                onClick = {},
                onDelete = {},
            )
            PresetRow(
                name = "Slow calls",
                filter = FilterState(minDuration = 500L),
                active = false,
                countFor = { 7 },
                onClick = {},
                onDelete = {},
            )
            SavePresetCta(onClick = {})
            Text(
                "From this app".uppercase(),
                style = NetstatType.SectionLabel,
                modifier = Modifier.padding(top = 14.dp),
            )
            // No trash: this one came from NetstatConfig, and the row has to show that.
            PresetRow(
                name = "Checkout errors",
                filter = FilterState(methods = setOf("POST"), statusBuckets = setOf("5xx"), pathContains = "/checkout"),
                active = false,
                countFor = { 3 },
                onClick = {},
                builtIn = true,
            )
        }
    }
}

/** The state right after a trash tap: the row is gone and Undo is offered inside the sheet. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SavedPresetsUndoPreview() {
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved presets".uppercase(), style = NetstatType.SectionLabel)
                PresetRow(
                    name = "Checkout debugging",
                    filter = FilterState(methods = setOf("POST"), statusBuckets = setOf("4xx", "5xx")),
                    active = false,
                    countFor = { 19 },
                    onClick = {},
                    onDelete = {},
                )
                SavePresetCta(onClick = {})
            }
            NetstatSnackbar(
                message = "Preset “Slow calls” deleted",
                actionLabel = "Undo",
                showCheck = false,
            )
        }
    }
}
