package aam.netstat.internal.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * The Netstat text scale — the single source of truth for every text configuration in the
 * inspector UI, transcribed from the `Netstat.dc.html` design doc's recurring roles.
 *
 * These are semantic roles (section label, mono value, meta line, code, badge…) that don't map
 * onto Material 3's [androidx.compose.material3.Typography] slots, so screens use these presets
 * directly: `Text(url, style = NetstatType.Value)`. Where a call site needs a one-off tweak,
 * copy the preset: `NetstatType.Meta.copy(color = NetstatColors.Error)`.
 *
 * Roles whose color varies by context (values, badges, chips, banner headings) default to
 * [NetstatColors.TextPrimary] — override with `.copy(color = …)`. Fixed-color roles bake the color in.
 */
internal object NetstatType {

    // ── App bar ────────────────────────────────────────────────────────────────
    /** App-bar title. Roboto Medium 15. */
    val ScreenTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        color = NetstatColors.TextPrimary,
    )
    /** App-bar subtitle / request line. Mono 12, muted. */
    val ScreenSubtitle = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = NetstatColors.TextMuted,
    )
    /** Empty-state wordmark. Roboto Medium 22. */
    val Wordmark = TextStyle(
        fontFamily = RobotoFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium,
        color = NetstatColors.TextPrimary,
    )

    // ── Card structure ───────────────────────────────────────────────────────────
    /** Uppercase card / stat label. Roboto Medium 11, tracked, tertiary. Caller uppercases. */
    val SectionLabel = TextStyle(
        fontFamily = RobotoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp, color = NetstatColors.TextTertiary,
    )
    /** Card / row title ("Body", "Timing breakdown", drill titles). Roboto Medium 14. */
    val CardTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        color = NetstatColors.TextPrimary,
    )
    /** Banner heading ("Connection is secure", "Request failed"). Roboto Medium 16. Color varies. */
    val BannerTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium,
        color = NetstatColors.TextPrimary,
    )
    /** Banner subline. Roboto 12. Color varies. */
    val BannerSubtitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 12.sp, color = NetstatColors.TextPrimary,
    )

    // ── Stat cells ────────────────────────────────────────────────────────────────
    /** Primary stat value. Mono Bold 17. Color often overridden (status green, method blue…). */
    val StatValue = TextStyle(
        fontFamily = MonoFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        color = NetstatColors.TextPrimary,
    )
    /** Secondary stat value (Protocol, Duration…). Mono Bold 15. */
    val StatValueSmall = TextStyle(
        fontFamily = MonoFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        color = NetstatColors.TextPrimary,
    )

    // ── Values / rows ────────────────────────────────────────────────────────────
    /** Mono value: URL, key/value, header value. Mono 13, primary. */
    val Value = TextStyle(
        fontFamily = MonoFamily, fontSize = 13.sp, color = NetstatColors.TextPrimary,
    )
    /** Meta line: host · size · time. Mono 12, muted. */
    val Meta = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = NetstatColors.TextMuted,
    )
    /** Explanatory / body copy. Roboto 13, secondary. */
    val Body = TextStyle(
        fontFamily = RobotoFamily, fontSize = 13.sp, color = NetstatColors.TextSecondary,
    )
    /** JSONPath breadcrumb value. Mono 12, accent. */
    val Path = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = NetstatColors.Accent,
    )

    // ── Chips / badges ───────────────────────────────────────────────────────────
    /** Method / status / direction badge text. Mono Bold 11. Color per role. */
    val Badge = TextStyle(
        fontFamily = MonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = NetstatColors.TextPrimary,
    )
    /** Status badge (slightly larger). Mono Bold 12. Color per role. */
    val BadgeLarge = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        color = NetstatColors.TextPrimary,
    )
    /** Tag / filter chip label. Roboto Medium 12. Color per role. */
    val Chip = TextStyle(
        fontFamily = RobotoFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        color = NetstatColors.TextPrimary,
    )

    // ── Code surfaces ────────────────────────────────────────────────────────────
    /** Code / JSON line. Mono 12.5, line-height 24, primary. */
    val Code = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.5.sp, lineHeight = 24.sp,
        color = NetstatColors.TextPrimary,
    )
    /** Gutter line number. Mono 12.5, faint. */
    val LineNumber = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.5.sp, color = NetstatColors.LineNumber,
    )

    // ── Captions / hints ─────────────────────────────────────────────────────────
    /** Small caption / faint hint. Roboto 11, faint. */
    val Caption = TextStyle(
        fontFamily = RobotoFamily, fontSize = 11.sp, color = NetstatColors.TextFaint,
    )
    /** Input placeholder / search hint. Roboto 14, faint. */
    val Hint = TextStyle(
        fontFamily = RobotoFamily, fontSize = 14.sp, color = NetstatColors.TextFaint,
    )
}

/**
 * Uppercase section/stat label — [NetstatType.SectionLabel] with the text uppercased.
 * The design's card labels are always upper-cased tracked tertiary text.
 */
@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text = text.uppercase(), style = NetstatType.SectionLabel, modifier = modifier)
}

/**
 * A single-line meta value (host / size / time) — [NetstatType.Meta] with ellipsis clamping,
 * the near-universal treatment for these mono muted runs.
 */
@Composable
internal fun MetaText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = NetstatType.Meta,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** The " · " separator between meta values — every meta row in the design uses this glyph. */
@Composable
internal fun MetaDot(modifier: Modifier = Modifier) {
    Text(" · ", style = NetstatType.Meta.copy(color = NetstatColors.Outline), modifier = modifier)
}
