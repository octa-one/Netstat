package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import aam.netstat.internal.ui.theme.tagColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared building blocks for the Netstat inspector, transcribed from the
 * `Netstat.dc.html` design doc. Used by the transaction list and detail screens.
 */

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
        status == "in_progress" || statusCode == null -> "···"
        else -> statusCode.toString()
    }
    Pill(text = label, role = role, fontSize = 12.sp, horizontal = 8.dp, modifier = modifier)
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

/**
 * A label-over-value cell used by the detail 2x2 stat grid (1d/1L) and the WS frame grid (1n).
 * [valueFontSize] defaults to the 17sp primary size; pass 15sp for secondary cells (Protocol,
 * Duration) per the design. [valueFontFamily] can switch to Roboto (e.g. the WS "Received" cell),
 * and [leadingIcon] adds a small glyph before the value (the WS direction arrow).
 * [valueSuffix] renders a smaller de-emphasized trailing run (e.g. "200" + " OK").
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
) {
    Column(
        modifier = modifier
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Text(text = label.uppercase(), style = NetstatType.SectionLabel)
        Spacer(Modifier.height(5.dp))
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                androidx.compose.material3.Icon(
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
                        color = valueColor,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Pill(
    text: String,
    role: RoleColors,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    horizontal: androidx.compose.ui.unit.Dp = 7.dp,
    radius: androidx.compose.ui.unit.Dp = 7.dp,
) {
    Text(
        text = text,
        style = NetstatType.Badge.copy(fontSize = fontSize, color = role.content),
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(role.container)
            .padding(horizontal = horizontal, vertical = 3.dp),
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
            }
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
            StatCell(label = "Size", value = "1.2", valueSuffix = "KB", modifier = Modifier.weight(1f))
        }
    }
}
