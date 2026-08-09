package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import aam.netstat.internal.ui.theme.tagColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Shared building blocks for the Netstat inspector, transcribed from the
 * `Netstat.dc.html` design doc. Used by the transaction list and detail screens.
 */

/** Redacted header/field values are stored as this sentinel by the capture pipeline. */
internal const val REDACTION_SENTINEL = "**"

private const val MASKED_DOTS = "••••••••••••"

/** The design's universal container: flat card surface, rounded 16dp. */
@Composable
internal fun NetstatCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = NetstatColors.Card,
    shape: Shape = NetstatShapes.Card,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.clip(shape).background(color)
    val interactive = if (onClick != null) base.clickable(onClick = onClick) else base
    Column(modifier = interactive.padding(contentPadding), content = content)
}

/** Colored pill for an HTTP method / `WS`. WS uses the 8dp chip radius; HTTP methods use 7dp. */
@Composable
internal fun MethodBadge(method: String?, modifier: Modifier = Modifier) {
    val role = methodColors(method)
    val isWs = method.equals("WS", ignoreCase = true) || method.equals("WEBSOCKET", ignoreCase = true)
    Pill(
        text = method?.uppercase().orEmpty(),
        role = role,
        fontSize = 11.sp,
        radius = if (isWs) 8.dp else 7.dp,
        modifier = modifier,
    )
}

/** Colored pill for a status code / `FAILED` / pending. */
@Composable
internal fun StatusBadge(statusCode: Int?, status: String, modifier: Modifier = Modifier) {
    val role = statusColors(statusCode, status)
    val label = when {
        status == "failed" -> "FAILED"
        // A code that arrived before the process died is still the code; only a row that never got
        // one has nothing to show, and "···" would promise it is still coming.
        status == "interrupted" && statusCode == null -> "—"
        status == "in_progress" || statusCode == null -> "···"
        else -> statusCode.toString()
    }
    Pill(text = label, role = role, fontSize = 12.sp, horizontal = 8.dp, modifier = modifier)
}

/** RECV/SENT direction pill for a WebSocket frame. [compact] = the smaller title-row variant. */
@Composable
internal fun WsDirectionBadge(
    direction: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val role = wsDirectionColors(direction)
    val isSent = direction?.lowercase() in setOf("sent", "send", "outgoing")
    Row(
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(role.container)
            .padding(horizontal = if (compact) 7.dp else 8.dp, vertical = if (compact) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!compact) {
            Icon(
                if (isSent) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                contentDescription = null,
                tint = role.content,
                modifier = Modifier.size(11.dp),
            )
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text = if (isSent) "SENT" else "RECV",
            style = NetstatType.Badge.copy(fontSize = if (compact) 10.sp else 11.sp, color = role.content),
        )
    }
}

/**
 * A small color-coded tag chip (Roboto). Each tag gets a stable fg/bg from [tagColors].
 * [compact] = the list-card style (11sp, 8x3 padding); default = the detail-card style (12sp, 11x5).
 */
@Composable
internal fun TagChip(label: String, modifier: Modifier = Modifier, compact: Boolean = false) {
    val role = tagColors(label)
    Text(
        text = label,
        style = NetstatType.Chip.copy(
            fontSize = if (compact) 11.sp else 12.sp,
            color = role.content,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(role.container)
            .padding(
                horizontal = if (compact) 8.dp else 11.dp,
                vertical = if (compact) 3.dp else 5.dp,
            ),
    )
}

/** Neutral count chip: mono 11 tertiary on the grey chip surface ("6", "204 No Content"). */
@Composable
internal fun CountChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = MonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        color = RolePalette.Neutral.content,
        maxLines = 1,
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(RolePalette.Neutral.container)
            .padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

/**
 * The design's universal toolbar chip (view toggles JSON/Raw/Hex, search-option chips):
 * mono label, accent-container when active, field grey when off.
 */
/**
 * The mono toggle of the body toolbar: grey field when off, accent container when on. [height]
 * fixes it to the search bar's 34dp row (3d/3e), where [showCheck] also puts a check before the
 * label; left null it sizes to its padding, as the view toolbar wants.
 */
@Composable
internal fun TogglePill(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 11.5.sp,
    showCheck: Boolean = false,
) {
    val checked = active && showCheck
    Row(
        modifier = modifier
            .let { if (height != null) it.height(height) else it }
            .clip(NetstatShapes.Chip)
            .background(if (active) NetstatColors.AccentContainer else NetstatColors.Field)
            .clickable(onClick = onClick)
            .padding(horizontal = if (checked) 12.dp else 13.dp, vertical = if (height == null) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (checked) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = NetstatColors.OnAccentContainer,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            fontFamily = MonoFamily,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = fontSize,
            color = if (active) NetstatColors.OnAccentContainer else NetstatColors.TextTertiary,
        )
    }
}

/**
 * A pill with a leading dot instead of a glyph: "● LIVE" on an open stream's list row (3j),
 * "● STREAMING" on its body screen (3m). The dot is the design's own liveness mark — it reads as
 * "still happening" where a static label would not.
 */
@Composable
internal fun DotPill(
    text: String,
    role: RoleColors,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
) {
    Row(
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(role.container)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(role.content))
        Text(text, style = NetstatType.Badge.copy(fontSize = fontSize, color = role.content))
    }
}

/**
 * The full-width tinted strip a list card appends when it has something to say beyond its four
 * rows: the failure line of 1b and the "2 errors · UNAUTHENTICATED" of a GraphQL 200 (3c).
 */
@Composable
internal fun CardNoticeStrip(
    text: String,
    icon: ImageVector,
    role: RoleColors,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Chip)
            .background(role.container)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = role.content, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            fontFamily = MonoFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = role.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Masked dots + amber "redacted" chip — how every redacted value renders (headers, fields). */
@Composable
internal fun RedactedValue(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MaskedDots()
        KeyBadge("redacted", tone = RolePalette.Warn)
    }
}

/** The dotted mask standing in for a redacted value. */
@Composable
internal fun MaskedDots(modifier: Modifier = Modifier) {
    Text(
        MASKED_DOTS,
        style = NetstatType.Meta.copy(color = NetstatColors.TextFaint, letterSpacing = 0.12.em),
        modifier = modifier,
    )
}

/**
 * The small qualifier chip: "decoded" / "1 of 2" (neutral), "redacted" (amber), or — with [mono] —
 * a cookie attribute like `SameSite=Lax` (1u). Roboto 10 or JetBrains Mono 10.5 on the role
 * container, 8dp radius.
 */
@Composable
internal fun KeyBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: RoleColors = RolePalette.Neutral,
    mono: Boolean = false,
) {
    Text(
        text = text,
        style = if (mono) {
            NetstatType.Chip.copy(fontSize = 10.5.sp, fontFamily = MonoFamily, color = tone.content)
        } else {
            NetstatType.Chip.copy(fontSize = 10.sp, color = tone.content)
        },
        maxLines = 1,
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(tone.container)
            .padding(horizontal = if (mono) 8.dp else 6.dp, vertical = if (mono) 2.dp else 1.dp),
    )
}


/**
 * The shared copy affordance (2k). The design draws an 18dp glyph, which on its own is far under
 * the 44dp minimum touch target — copy is the most-used gesture in the inspector, so the glyph is
 * kept at its design size and centered inside a 40dp circular hit area. Also used for the
 * destructive preset delete (pass [icon] / [tint]).
 */
@Composable
internal fun CopyIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.ContentCopy,
    tint: Color = NetstatColors.TextMuted,
    iconSize: androidx.compose.ui.unit.Dp = 18.dp,
    targetSize: androidx.compose.ui.unit.Dp = 40.dp,
) {
    Box(
        modifier = modifier.size(targetSize).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** The full-bleed hairline separating rows inside a card. */
@Composable
internal fun CardRowDivider(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
}

/**
 * A card's section header: title, optional [count] chip or [badge] slot, optional [leadingIcon]
 * and a trailing slot (copy / expand affordance) — "Headers 12", "Parameters 5",
 * "Body application/json 4.1 KB".
 */
@Composable
internal fun CardSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val base = modifier.fillMaxWidth()
    // With a trailing [CopyIconButton] the 40dp target sets the row height, so the padding shrinks
    // to keep the design's 46dp header and the glyph optically where the 18dp icon used to sit.
    val hasTrailing = trailing != null
    Row(
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base)
            .padding(
                start = 14.dp,
                end = if (hasTrailing) 3.dp else 14.dp,
                top = if (hasTrailing) 3.dp else 13.dp,
                bottom = if (hasTrailing) 3.dp else 13.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leadingIcon?.invoke()
        Text(title, style = NetstatType.CardTitle)
        if (count != null) CountChip(count.toString())
        badge?.invoke()
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** The blue content-type chip that labels a body ("application/json") — 1e/1f/2c–2g. */
@Composable
internal fun ContentTypePill(contentType: String, modifier: Modifier = Modifier) {
    Text(
        text = contentType,
        fontFamily = MonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        color = NetstatColors.RequestBlue,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(NetstatShapes.Chip)
            .background(NetstatColors.RequestBlueContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * The single key/value row anatomy of the design: a fixed-width mono key beside a flexible value,
 * with optional qualifier [tags] ("decoded", "1 of 2") wrapping after it. Shared by the headers
 * cards (1o), the query parameters of 1t and the cookies of 1u, so the 138dp key column and the
 * row padding are defined once. A value equal to [REDACTION_SENTINEL] renders as [RedactedValue].
 *
 * Callers stack these inside a [NetstatCard] separated by [CardRowDivider] hairlines.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyValueRow(
    name: String,
    value: String,
    modifier: Modifier = Modifier,
    keyWidth: androidx.compose.ui.unit.Dp = 138.dp,
    tags: List<String> = emptyList(),
    tagTone: RoleColors = RolePalette.Neutral,
) {
    val redacted = value == REDACTION_SENTINEL
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        // A row carrying chips centres them against the value; a plain one top-aligns so the key
        // stays on the first line of a value that wraps.
        verticalAlignment = if (redacted || tags.isNotEmpty()) Alignment.CenterVertically else Alignment.Top,
    ) {
        Text(name, style = NetstatType.Meta.copy(color = NetstatColors.TextTertiary), modifier = Modifier.width(keyWidth))
        when {
            redacted -> RedactedValue(modifier = Modifier.weight(1f))
            tags.isEmpty() -> Text(
                value,
                style = NetstatType.Meta.copy(color = NetstatColors.TextPrimary),
                modifier = Modifier.weight(1f),
            )
            else -> FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(value, style = NetstatType.Meta.copy(color = NetstatColors.TextPrimary))
                tags.forEach { KeyBadge(it, tone = tagTone) }
            }
        }
    }
}

/** A header row — [KeyValueRow] over the joined values, kept so header callers read as headers. */
@Composable
internal fun HeaderValueRow(
    name: String,
    values: List<String>,
    modifier: Modifier = Modifier,
    keyWidth: androidx.compose.ui.unit.Dp = 138.dp,
) {
    KeyValueRow(name = name, value = values.joinToString(", "), modifier = modifier, keyWidth = keyWidth)
}

/**
 * A label-over-value cell used by the detail 2x2 stat grid (1d/1L) and the WS frame grid (1n).
 * [valueFontSize] defaults to the 17sp primary size; pass 15sp for secondary cells (Protocol,
 * Duration) per the design. [valueFontFamily] can switch to Roboto (e.g. the WS "Received" cell),
 * and [leadingIcon] adds a small glyph before the value (the WS direction arrow).
 * [valueSuffix] renders a smaller de-emphasized trailing run (e.g. "200" + " OK");
 * [valueSuffixColor] overrides its color (e.g. muted "0x1" after an opcode).
 */
@Composable
internal fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = NetstatColors.TextPrimary,
    valueFontSize: androidx.compose.ui.unit.TextUnit = 17.sp,
    valueFontFamily: androidx.compose.ui.text.font.FontFamily = MonoFamily,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    valueSuffix: String? = null,
    valueSuffixColor: Color? = null,
) {
    Column(
        modifier = modifier
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text(text = label.uppercase(), style = NetstatType.SectionLabel)
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = valueColor,
                    modifier = Modifier.height(16.dp).padding(end = 4.dp),
                )
            }
            Text(
                text = value,
                style = NetstatType.StatValue.copy(
                    fontSize = valueFontSize,
                    fontFamily = valueFontFamily,
                    color = valueColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (valueSuffix != null) {
                Text(
                    text = " $valueSuffix",
                    style = NetstatType.StatValue.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = valueFontFamily,
                        color = valueSuffixColor ?: valueColor,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Base colored chip: mono bold text on a [RoleColors] container. Also the design's small
 * status chip (WS "101", pinning "ENFORCED", GET method chips outside the list card).
 */
@Composable
internal fun Pill(
    text: String,
    role: RoleColors,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    horizontal: androidx.compose.ui.unit.Dp = 7.dp,
    vertical: androidx.compose.ui.unit.Dp = 3.dp,
    radius: androidx.compose.ui.unit.Dp = 7.dp,
    fontWeight: FontWeight = FontWeight.Bold,
    /** Struck through for a clause an import refused — 3p's "Rejected · ignored" chips. */
    textDecoration: androidx.compose.ui.text.style.TextDecoration? = null,
) {
    Text(
        text = text,
        style = NetstatType.Badge.copy(
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = role.content,
            textDecoration = textDecoration,
        ),
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(role.container)
            .padding(horizontal = horizontal, vertical = vertical),
    )
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun BadgesPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MethodBadge("GET")
                MethodBadge("POST")
                MethodBadge("DELETE")
                MethodBadge("WS")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(200, "success")
                StatusBadge(404, "success")
                StatusBadge(null, "failed")
                StatusBadge(null, "in_progress")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagChip("api-v1")
                TagChip("write", compact = true)
                CountChip("6")
                CountChip("204 No Content")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WsDirectionBadge("sent")
                WsDirectionBadge("received")
                WsDirectionBadge("received", compact = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TogglePill("JSON", active = true, onClick = {})
                TogglePill("Raw", active = false, onClick = {})
                TogglePill("Hex", active = false, onClick = {})
            }
            RedactedValue()
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatCardPreview() {
    NetstatTheme {
        NetstatCard(modifier = Modifier.padding(12.dp)) {
            Text("Card title", style = NetstatType.CardTitle)
            Spacer(Modifier.height(6.dp))
            Text("Card body content", style = NetstatType.Body)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatCellPreview() {
    NetstatTheme {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCell(label = "Duration", value = "142", valueSuffix = "ms", modifier = Modifier.weight(1f))
            StatCell(
                label = "Opcode",
                value = "text",
                valueSuffix = "0x1",
                valueSuffixColor = NetstatColors.TextMuted,
                valueFontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun HeaderValueRowPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Card)) {
            HeaderValueRow("content-type", listOf("application/json"))
            HeaderValueRow("authorization", listOf(REDACTION_SENTINEL))
        }
    }
}

