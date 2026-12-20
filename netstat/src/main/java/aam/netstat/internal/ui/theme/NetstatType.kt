package aam.netstat.internal.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/** The mono size every code surface is set at. Named because layout maths depends on it. */
internal val CodeFontSize = 12.5.sp

/** The mono face's own height at [CodeFontSize], a hair over: code is read in many lines. */
private val CodeLineHeight = 17.sp

/** Keeps every line at that height, the first and the last too. */
private val CodeLineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * The Netstat text scale — the single source of truth for every text configuration in the
 * inspector UI, transcribed from the `Netstat.dc.html` design doc's recurring roles.
 *
 * These are semantic roles (section label, mono value, meta line, code, badge…) that don't map
 * onto Material 3's [androidx.compose.material3.Typography] slots, so screens use these presets
 * directly: `Text(url, style = NetstatType.Value)`. Where a call site needs a one-off tweak,
 * copy the preset: `NetstatType.Meta.copy(color = c.Error)`.
 *
 * Roles whose color varies by context (values, badges, chips, banner headings) default to
 * [NetstatPalette.TextPrimary] — override with `.copy(color = …)`. Fixed-color roles bake the color in.
 *
 * Because they bake a color in, the scale is per-theme: one instance is built from each palette
 * and [NetstatType] hands back the one in force, so a call site still writes `NetstatType.Meta`.
 */
@Immutable
internal class NetstatTypeSet(c: NetstatPalette) {

    // ── App bar ────────────────────────────────────────────────────────────────
    /** App-bar title. Roboto Medium 15. */
    val ScreenTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        color = c.TextPrimary,
    )
    /** App-bar subtitle / request line. Mono 12, muted. */
    val ScreenSubtitle = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = c.TextMuted,
    )
    /** Empty-state wordmark. Roboto Medium 22. */
    val Wordmark = TextStyle(
        fontFamily = RobotoFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium,
        color = c.TextPrimary,
    )

    // ── Card structure ───────────────────────────────────────────────────────────
    /** Uppercase card / stat label. Roboto Medium 11, tracked, tertiary. Caller uppercases. */
    val SectionLabel = TextStyle(
        fontFamily = RobotoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp, color = c.TextTertiary,
    )
    /** Card / row title ("Body", "Timing breakdown", drill titles). Roboto Medium 14. */
    val CardTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        color = c.TextPrimary,
    )
    /** Banner heading ("Connection is secure", "Request failed"). Roboto Medium 16. Color varies. */
    val BannerTitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium,
        color = c.TextPrimary,
    )
    /** Banner subline. Roboto 12. Color varies. */
    val BannerSubtitle = TextStyle(
        fontFamily = RobotoFamily, fontSize = 12.sp, color = c.TextPrimary,
    )

    // ── Stat cells ────────────────────────────────────────────────────────────────
    /** Primary stat value. Mono Bold 17. Color often overridden (status green, method blue…). */
    val StatValue = TextStyle(
        fontFamily = MonoFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        color = c.TextPrimary,
    )
    /** Secondary stat value (Protocol, Duration…). Mono Bold 15. */
    val StatValueSmall = TextStyle(
        fontFamily = MonoFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        color = c.TextPrimary,
    )

    // ── Values / rows ────────────────────────────────────────────────────────────
    /** Mono value: URL, key/value, header value. Mono 13, primary. */
    val Value = TextStyle(
        fontFamily = MonoFamily, fontSize = 13.sp, color = c.TextPrimary,
    )
    /** Meta line: host · size · time. Mono 12, muted. */
    val Meta = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = c.TextMuted,
    )
    /** Explanatory / body copy. Roboto 13, secondary. */
    val Body = TextStyle(
        fontFamily = RobotoFamily, fontSize = 13.sp, color = c.TextSecondary,
    )
    /** JSONPath breadcrumb value. Mono 12, accent. */
    val Path = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, color = c.Accent,
    )

    // ── Chips / badges ───────────────────────────────────────────────────────────
    /** Method / status / direction badge text. Mono Bold 11. Color per role. */
    val Badge = TextStyle(
        fontFamily = MonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = c.TextPrimary,
    )
    /** Every chip's label: tags, filters, qualifiers. Mono Bold 12, the weight of [Badge]. Color per role. */
    val Chip = TextStyle(
        fontFamily = MonoFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        color = c.TextPrimary,
    )
    /** A small button's label ("Resume", "Copy pin"): an action, not a chip. Roboto Medium 12. */
    val Action = TextStyle(
        fontFamily = RobotoFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        color = c.TextPrimary,
    )

    // ── Code surfaces ────────────────────────────────────────────────────────────
    /**
     * Code / JSON line. Mono 12.5, line-height 17, primary. Untrimmed: by default Compose cuts the
     * leading off a text's first and last line, so a one-line row came out lower than the lines of a
     * row that wraps, and wrapped values stood further apart than everything around them.
     */
    val Code = TextStyle(
        fontFamily = MonoFamily, fontSize = CodeFontSize, lineHeight = CodeLineHeight,
        lineHeightStyle = CodeLineHeightStyle, color = c.TextPrimary,
    )
    /** Gutter line number. Mono 12.5, faint, on the line of the [Code] beside it. */
    val LineNumber = TextStyle(
        fontFamily = MonoFamily, fontSize = CodeFontSize, lineHeight = CodeLineHeight,
        lineHeightStyle = CodeLineHeightStyle, color = c.LineNumber,
    )

    // ── Captions / hints ─────────────────────────────────────────────────────────
    /** Small caption / faint hint. Roboto 11, faint. */
    val Caption = TextStyle(
        fontFamily = RobotoFamily, fontSize = 11.sp, color = c.TextFaint,
    )
    /** Input placeholder / search hint. Roboto 14, faint. */
    val Hint = TextStyle(
        fontFamily = RobotoFamily, fontSize = 14.sp, color = c.TextFaint,
    )
}

private val LightType = NetstatTypeSet(NetstatLightPalette)
private val DarkType = NetstatTypeSet(NetstatDarkPalette)

/** The scale in force. Provided by [NetstatTheme] alongside [LocalNetstatPalette]. */
internal val LocalNetstatType = staticCompositionLocalOf { LightType }

internal fun netstatTypeFor(palette: NetstatPalette): NetstatTypeSet =
    if (palette.isDark) DarkType else LightType

/** The text scale of the current theme — `NetstatType.Meta`, as it always read. */
internal val NetstatType: NetstatTypeSet
    @Composable @ReadOnlyComposable get() = LocalNetstatType.current

/**
 * Uppercase section/stat label — [NetstatType.SectionLabel] with the text uppercased.
 * The design's card labels are always upper-cased tracked tertiary text.
 */
@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text = text.uppercase(), style = NetstatType.SectionLabel, modifier = modifier)
}
