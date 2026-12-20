package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.CardActionPadding
import aam.netstat.internal.ui.common.CardInset
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatFilledButton
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.NetstatTonalButton
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.netstatCardSurface
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** How long the field has to settle before the match count is queried. */
private const val COUNT_DEBOUNCE_MS = 250L

/**
 * Designs 3o / 3p — a preset string, parsed and shown before anything is applied.
 *
 * Nothing here applies on paste. An imported preset is a filter written by someone else, possibly
 * by hand, possibly by a newer build; the sheet's job is to say what it would do — clause by clause,
 * plus how much of the current capture it would leave on screen — and let that be refused. A bad
 * value blocks the import; an unrecognised key is only reported and dropped (3p).
 *
 * This is the deliberate, user-opened path. `Netstat.show(context, preset)` does not come through
 * here: a preset handed to the launch call is applied straight to the list, because the developer
 * writing that call already knows what they asked for.
 */
@Composable
internal fun ImportPresetSheet(
    capturedCount: Int,
    countFor: suspend (FilterState) -> Int,
    onApply: (FilterState) -> Unit,
    onApplyAndSave: (String, FilterState) -> Unit,
    onDismiss: () -> Unit,
    /** Names already in use. An import may not quietly take one over — it is asked to pick another. */
    takenNames: Set<String> = emptySet(),
) {
    // The sheet outlives a rotation now, so the string pasted into it has to as well — retyping a
    // preset someone sent you is exactly the work this screen exists to avoid.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var naming by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val focus = remember { FocusRequester() }

    val result = remember(field.text) { field.text.takeIf { it.isNotBlank() }?.let(::parsePresetString) }
    val matches by produceState<Int?>(null, result?.filter) {
        val filter = result?.filter
        value = null
        if (filter != null && result.isApplicable) {
            delay(COUNT_DEBOUNCE_MS)
            value = countFor(filter)
        }
    }

    NetstatSheet(title = "Import preset", onDismiss = onDismiss) {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scrollEdge(scroll)
                .verticalScroll(scroll)
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PresetStringField(
                value = field,
                onValueChange = { field = it },
                errorSpans = result?.errors?.map { it.span }.orEmpty(),
                focusRequester = focus,
            )

            if (result == null) {
                EmptyImportHint(
                    onPaste = {
                        val text = clipboard.getText()?.text.orEmpty()
                        if (text.isNotBlank()) field = TextFieldValue(text, TextRange(text.length))
                    },
                )
            } else {
                result.errors.forEach { ProblemLine(it) }
                result.warnings.forEach { WarningCard(it) }
                ParseResultCard(result, matches, capturedCount)

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NetstatFilledButton(
                        label = "Apply and save",
                        enabled = result.isApplicable,
                        onClick = {
                            // No name, or one that is spoken for: ask. The name in the string was
                            // chosen on someone else's device and has no claim on this one.
                            val name = result.name
                            if (name.isNullOrBlank() || takenNames.reserves(name)) {
                                naming = true
                            } else {
                                onApplyAndSave(name, result.filter)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    // Nothing to apply is as much a dead end as a bad value — both send the user
                    // back to the field rather than offering to apply an empty filter, which would
                    // silently clear whatever is on screen.
                    if (result.isApplicable) {
                        NetstatTonalButton("Apply once", onClick = { onApply(result.filter) })
                    } else {
                        NetstatTonalButton("Fix", onClick = { focus.requestFocus() })
                    }
                }
            }
        }
    }

    // A string with no usable name still deserves to be saved; the same prompt the Saved sheet uses
    // asks for one rather than inventing "Imported preset 3". A taken name arrives pre-filled, so
    // the reason the dialog opened is visible instead of having to be guessed.
    if (naming && result != null) {
        PresetNameDialog(
            descriptor = result.filter.describe(),
            initialName = result.name.orEmpty(),
            takenNames = takenNames,
            onConfirm = { name -> naming = false; onApplyAndSave(name, result.filter) },
            onDismiss = { naming = false },
        )
    }
}

/**
 * The pasted string, editable, with the exact substring each error blames tinted and underlined —
 * "somewhere in this line" is not an actionable error message for a format meant to be hand-edited.
 */
@Composable
private fun PresetStringField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    errorSpans: List<IntRange>,
    focusRequester: FocusRequester,
) {
    val borderColor = if (errorSpans.isEmpty()) NetstatColors.Accent else NetstatColors.Error
    val errorTint = NetstatColors.Error
    val errorBlock = NetstatColors.ErrorBlock
    val transformation = remember(errorSpans, errorTint, errorBlock) {
        ErrorSpanTransformation(errorSpans, errorTint, errorBlock)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .netstatCardSurface(NetstatColors.Screen)
            .border(2.dp, borderColor, NetstatShapes.Card)
            .padding(CardActionPadding),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                fontFamily = MonoFamily,
                fontSize = 12.5.sp,
                lineHeight = 20.sp,
                color = NetstatColors.TextPrimary,
            ),
            cursorBrush = SolidColor(borderColor),
            visualTransformation = transformation,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            decorationBox = { inner ->
                if (value.text.isEmpty()) {
                    Text(
                        "netstat:1;method=POST;status=5xx",
                        style = NetstatType.Value.copy(fontSize = 12.5.sp, color = NetstatColors.TextFaint),
                    )
                }
                inner()
            },
        )
    }
}

/** Spans are byte-for-byte offsets into the same text, so the mapping stays the identity. */
private class ErrorSpanTransformation(
    private val spans: List<IntRange>,
    private val tint: Color,
    private val background: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (spans.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val annotated = buildAnnotatedString {
            append(text.text)
            spans.forEach { span ->
                val start = span.first.coerceIn(0, text.length)
                val end = (span.last + 1).coerceIn(start, text.length)
                if (end > start) {
                    addStyle(
                        SpanStyle(
                            color = tint,
                            background = background,
                            textDecoration = TextDecoration.Underline,
                        ),
                        start,
                        end,
                    )
                }
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }
}

@Composable
private fun EmptyImportHint(onPaste: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Paste a preset string someone shared. It is read and shown here first — nothing is " +
                "applied until you say so.",
            style = NetstatType.Body.copy(fontSize = 12.5.sp, lineHeight = 19.sp, color = NetstatColors.TextMuted),
        )
        Row(
            modifier = Modifier
                .netstatCardSurface()
                .clickable(onClick = onPaste)
                .padding(horizontal = CardInset, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                Icons.Outlined.ContentPaste,
                contentDescription = null,
                tint = NetstatColors.TextSecondary,
                modifier = Modifier.size(17.dp),
            )
            Text(
                "Paste from clipboard",
                style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = NetstatColors.TextSecondary),
            )
        }
    }
}

/** One refused clause: red glyph, the sentence that explains it (3p). */
@Composable
private fun ProblemLine(problem: PresetProblem) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = NetstatColors.Error,
            modifier = Modifier.size(16.dp).padding(top = 1.dp),
        )
        Text(
            problem.message,
            style = NetstatType.Body.copy(fontSize = 12.5.sp, lineHeight = 19.sp, color = NetstatColors.Error),
        )
    }
}

/** An unknown key is not a failure — amber card, and the import stays available (3p). */
@Composable
private fun WarningCard(problem: PresetProblem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .netstatCardSurface(NetstatColors.WarningRowBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = NetstatColors.Warning,
            modifier = Modifier.size(16.dp).padding(top = 1.dp),
        )
        Text(
            problem.message,
            style = NetstatType.Body.copy(fontSize = 12.5.sp, lineHeight = 19.sp, color = NetstatColors.WarningDark),
        )
    }
}

/**
 * What the string amounts to: a clean parse reads as one list (3o); anything refused splits it into
 * what would apply and what was dropped (3p), so the two are never confused for each other.
 */
@Composable
private fun ParseResultCard(result: PresetImport, matches: Int?, capturedCount: Int) {
    val clean = result.problems.isEmpty()
    NetstatCard(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (clean) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = NetstatColors.SecureGreen,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    result.name?.let { "Parsed as “$it”" } ?: "Parsed",
                    style = NetstatType.CardTitle.copy(fontSize = 13.sp),
                )
            }
        } else {
            Text("Would apply".uppercase(), style = NetstatType.SectionLabel)
        }

        if (result.applied.isEmpty()) {
            Text(
                "Nothing left to apply.",
                style = NetstatType.Body.copy(fontSize = 12.sp, color = NetstatColors.TextMuted),
            )
        } else {
            ClauseChips(result.applied.map { it to RolePalette.Neutral }, struck = false)
        }

        if (!clean) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
            Text("Rejected · ignored".uppercase(), style = NetstatType.SectionLabel)
            ClauseChips(
                result.problems.map { problem ->
                    problem.label to when (problem.severity) {
                        PresetProblem.Severity.Error -> ERROR_CHIP
                        PresetProblem.Severity.Warning -> RolePalette.Warn
                    }
                },
                struck = true,
            )
        }

        if (matches != null) {
            Text(
                "Matches $matches of $capturedCount captured requests",
                style = NetstatType.Meta.copy(fontSize = 11.5.sp),
            )
        }
    }
}

private val ERROR_CHIP: RoleColors
    @Composable @ReadOnlyComposable
    get() = RoleColors(NetstatColors.Error, NetstatColors.ErrorBlock)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClauseChips(chips: List<Pair<String, RoleColors>>, struck: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        chips.forEach { (label, role) ->
            Pill(
                text = label,
                role = role,
                fontSize = 11.5.sp,
                horizontal = 10.dp,
                vertical = 4.dp,
                textDecoration = if (struck) TextDecoration.LineThrough else null,
            )
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ImportParsedPreview() {
    NetstatTheme {
        val result = parsePresetString(
            "netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;tag=checkout;" +
                "dur>500ms;host=api.example.com",
        )
        Column(
            Modifier.background(NetstatColors.Screen).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ParseResultCard(result, matches = 19, capturedCount = 128)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetstatFilledButton("Apply and save", onClick = {}, modifier = Modifier.weight(1f))
                NetstatTonalButton("Apply once", onClick = {})
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ImportRejectedPreview() {
    NetstatTheme {
        val result = parsePresetString(
            "netstat:1;name=Checkout+debugging;method=POST;status=2xxx;frameType=binary;tag=checkout",
        )
        Column(
            Modifier.background(NetstatColors.Screen).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            result.errors.forEach { ProblemLine(it) }
            result.warnings.forEach { WarningCard(it) }
            ParseResultCard(result, matches = null, capturedCount = 128)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NetstatFilledButton("Apply and save", onClick = {}, enabled = false, modifier = Modifier.weight(1f))
                NetstatTonalButton("Fix", onClick = {})
            }
        }
    }
}
