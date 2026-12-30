package aam.netstat.internal.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Design tokens for the Netstat inspector UI, transcribed from the `Netstat.dc.html`
 * Claude Design doc (Material 3, blue accent). This is the single source of truth for the
 * palette; [NetstatTheme] maps the relevant subset onto the M3
 * [androidx.compose.material3.ColorScheme] and the custom components read the rest directly.
 *
 * **The doc specifies light; dark is derived from it.** Every token exists in both, and the two
 * lists below are kept in the same order so a pair can be read across. The derivation is not a
 * blind inversion — a *tier* survives the flip while an absolute lightness does not, so what is
 * held constant is the ordering inside a family: [TextPrimary] stays the strongest of the text
 * tiers, [ErrorTitle] stays the strongest of the error tiers, a container stays quieter than the
 * content that sits on it. Below, that means light containers become dark ones and dark contents
 * become light ones, with the *ranking* untouched.
 *
 * A screen never picks between the two: [NetstatColors] resolves the current one out of
 * [LocalNetstatPalette], so `NetstatColors.Card` reads the same at every call site it always did.
 * That is also why nothing outside this file may hold a token in a top-level `val` — see
 * [LocalNetstatPalette].
 */
@Immutable
internal class NetstatPalette(
    /** Whether this is the dark palette. Only for the handful of places that need the fact itself
     *  (system-bar icon contrast, an illustration that is drawn dark either way). */
    val isDark: Boolean,
    /** Histogram bar, non-peak — the frame-rate chart of 2r. */
    val ChartBar: Color,
    /** Track behind an indeterminate progress ring — "no frames yet" on 2s. */
    val SpinnerTrack: Color,
    // Surfaces
    val Screen: Color,
    val Card: Color,
    /** Sheets, menus — anything stacked above a card. The design's `containerHigh`. */
    val SurfaceHigh: Color,
    /**
     * Code and hex viewers, which sit *below* the page rather than above it. In the dark theme a
     * viewer at surface level is indistinguishable from the page around it.
     */
    val CodeSurface: Color,
    val CardPressed: Color,
    val Field: Color,
    val SurfaceHover: Color,
    val ChipBg: Color,
    /** Neutral info strip (2g "search unavailable"). */
    val NoticeGrey: Color,
    // Text tiers (primary → faint)
    val TextPrimary: Color,
    val TextSecondary: Color,
    val TextTertiary: Color,
    val TextMuted: Color,
    val TextFaint: Color,
    val LineNumber: Color,
    /** Label of a disabled filled button — [NetstatColors.Divider] is its fill. */
    val TextDisabled: Color,
    // Accent (blue)
    val Accent: Color,
    val AccentContainer: Color,
    val OnAccentContainer: Color,
    /** Subtitle sitting on an accent container — the "View all N frames" card of 1m. */
    val OnAccentContainerMuted: Color,
    /**
     * A surface *filled* with the accent — the search FAB, a filled action, the sheet's title bar.
     *
     * Its own token because the two themes disagree about what a filled accent is. Light fills with
     * [Accent] and sets white on it. Dark must not: the dark [Accent] is `#AAC7FF`, and a light slab
     * with white on it is both illegible and the brightest thing on the screen. The design's rule is
     * *filled accents become containers* — dark fills with the container and puts the accent in the
     * text. [onFill] is the deliberate exception, for the one selected control per screen.
     */
    val AccentFill: Color,
    val OnAccentFill: Color,
    /** The same inversion for a destructive fill — a confirm button, the failure icon tile. */
    val ErrorFill: Color,
    val OnErrorFill: Color,
    /** And for the one that reads as success — the TLS shield tile. */
    val SecureFill: Color,
    val OnSecureFill: Color,
    // Info blue (request drills, content-type pills, WS "text" chips)
    val RequestBlue: Color,
    val RequestBlueContainer: Color,
    // Dividers / hairlines
    val Divider: Color,
    val DividerStrong: Color,
    val Outline: Color,
    val AppBarDivider: Color,
    val SheetDivider: Color,
    val DotSeparator: Color,
    /** The lighter stripe of an in-progress timing segment (3b); the other one is [Outline]. */
    val Stripe: Color,
    /** Hollow chain marker and its connector on the certificate timeline (1j). */
    val ChainRing: Color,
    val ChainLine: Color,
    /** Dim behind a modal surface that draws its own scrim (the status-code sheet of 1s). */
    val Scrim: Color,
    /** Veil over a tinted card, for a block that has to read as inset on it (1L's error detail). */
    val InsetVeil: Color,
    // Error / failure
    val Error: Color,
    val ErrorContainer: Color,
    val ErrorBannerTop: Color,
    val ErrorBannerBottom: Color,
    val ErrorRowBg: Color,
    /** Icon tile on a pale error card — the 34dp warning tile of 2t/2z. */
    val ErrorTile: Color,
    /** Solid icon tile of a failed verdict; [ErrorFill] would sink into its gradient in the dark theme. */
    val ErrorHeroTile: Color,
    /** What could not be read of a pasted preset, in the import sheet. */
    val ErrorBlock: Color,
    val OnErrorContainer: Color,
    val ErrorTitle: Color,
    /** GraphQL's purple container, paired with [CodeSyntaxPalette.Attr] — the GQL chip (3c), the
     *  operation badge (3f), the `graphql` body pill (3g), the graphql-ws message chips (3k) and
     *  the query-parameters icon tile (1d). */
    val GraphQlContainer: Color,
    // Warning / amber (3xx, redacted values, expiring certificates)
    val Warning: Color,
    /** Amber strip inside a list card — 3c's "2 errors · UNAUTHENTICATED". */
    val WarningRowBg: Color,
    val WarningDark: Color,
    val WarningContainer: Color,
    val WarningBanner: Color,
    val WarningBannerTop: Color,
    val WarningFill: Color,
    val OnWarningFill: Color,
    val WarningBar: Color,
    // Search / glyphs
    val SearchHighlight: Color,
    val BadgeDot: Color,
    // Row tints for search matches in code surfaces
    val CurrentMatchRow: Color,
    val MatchRow: Color,
    // Secure / TLS success
    val SecureGreen: Color,
    val SecureContainer: Color,
    val SecureDark: Color,
    val SecureMid: Color,
    val SecureCell: Color,
    // Banner tones (the tinted status cards of 1v/2r/2s/2t/2y/2z/3a)
    val SuccessBanner: Color,
    val SuccessTile: Color,
    val SuccessTitle: Color,
    val SuccessSubtitle: Color,
    val WarningTile: Color,
    /** The snackbar is the one inverted surface: dark bar in the light theme, light bar in the
     *  dark one, so it reads as a layer above the app rather than another card of it. */
    val SnackBg: Color,
    val SnackText: Color,
    val SnackAction: Color,
    val SnackCheck: Color,
    // Sub-palettes
    val roles: RolePaletteSet,
    val timing: TimingPaletteSet,
    val code: CodeSyntaxPalette,
)

/** A foreground/background pair for a colored pill (method badge, status badge, tag). */
@Immutable
internal data class RoleColors(val content: Color, val container: Color)

/**
 * The design doc's recurring fg/bg chip pairs, named once. [methodColors], [statusColors],
 * [tagColors] and [wsDirectionColors] all draw from this palette; screens needing a specific
 * pair (WS RECV green chip, neutral chip, cookie brown) reference it directly instead of
 * re-declaring the hexes.
 */
@Immutable
internal class RolePaletteSet(
    /** GET / WS sent / feed tag. */
    val Blue: RoleColors,
    /** POST / WS received / success chip. */
    val Green: RoleColors,
    /** PUT / cookies / live tag. */
    val Amber: RoleColors,
    /** DELETE. */
    val Brown: RoleColors,
    /** PATCH. */
    val Violet: RoleColors,
    /** WS / orders tag. */
    val Teal: RoleColors,
    /** Pending / unknown / count chips. */
    val Neutral: RoleColors,
    /** HEAD / OPTIONS / any method with no colour of its own. */
    val Unknown: RoleColors,
    /** Cookie attributes (1u). */
    val Muted: RoleColors,
    /** GraphQL (3c/3f/3g/3k). */
    val Purple: RoleColors,
    val Info: RoleColors,
    val Warn: RoleColors,
) {
    internal val tags: List<RoleColors> = listOf(Blue, Teal, Amber, Green, Violet, Brown)
}

/** Per-phase timing segment colors + the neutral track/inactive greys of the timing bars. */
@Immutable
internal class TimingPaletteSet(
    val Dns: Color,
    val Tcp: Color,
    val Tls: Color,
    val Ttfb: Color,
    val Transfer: Color,
    val Track: Color,
    val Inactive: Color,
)

/** JSON/code syntax palette matching the design doc's highlighted samples. */
@Immutable
internal class CodeSyntaxPalette(
    val Key: Color,
    val StringVal: Color,
    val Number: Color,
    val Bool: Color,
    val NullVal: Color,
    val Punct: Color,
    /** XML attributes, form keys, query-parameter names. */
    val Attr: Color,
    val LineNumber: Color,
)

private val LightRoles = RolePaletteSet(
    Blue = RoleColors(Color(0xFF43608F), Color(0xFFE7ECF6)),
    Green = RoleColors(Color(0xFF3F6B54), Color(0xFFE7F0EA)),
    Amber = RoleColors(Color(0xFF7A6636), Color(0xFFF2ECDF)),
    Brown = RoleColors(Color(0xFF6E6156), Color(0xFFEFEBE8)),
    Violet = RoleColors(Color(0xFF5E5182), Color(0xFFEDE8F4)),
    Teal = RoleColors(Color(0xFF35696B), Color(0xFFE1EFEF)),
    Neutral = RoleColors(Color(0xFF5A5D66), Color(0xFFE3E1E9)),
    Unknown = RoleColors(Color(0xFF5A5D66), Color(0xFFECEBF1)),
    Muted = RoleColors(Color(0xFF5A5D66), Color(0xFFE7E6EE)),
    Purple = RoleColors(Color(0xFF6B4E9B), Color(0xFFEDE6F6)),
    Info = RoleColors(Color(0xFF1652C9), Color(0xFFDDE9FF)),
    Warn = RoleColors(Color(0xFF8A6100), Color(0xFFFBE7C0)),
)

/**
 * Read off the `8a`/`8d` mocks where they appear there, and derived by the same swap where they do
 * not: "semantic accents get lighter, containers get darker … so every status keeps its hue
 * identity at inverted lightness."
 */
private val DarkRoles = RolePaletteSet(
    Blue = RoleColors(Color(0xFF82AAFF), Color(0xFF22406E)),
    Green = RoleColors(Color(0xFFA6D6B4), Color(0xFF1B3A28)),
    Amber = RoleColors(Color(0xFFE0C08A), Color(0xFF2E2A20)),
    Brown = RoleColors(Color(0xFFD3C4B8), Color(0xFF332D28)),
    Violet = RoleColors(Color(0xFFC9A7F0), Color(0xFF2B2140)),
    Teal = RoleColors(Color(0xFF86D2D4), Color(0xFF10312F)),
    Neutral = RoleColors(Color(0xFFA9ACB6), Color(0xFF2A2C33)),
    Unknown = RoleColors(Color(0xFFA9ACB6), Color(0xFF22242B)),
    Muted = RoleColors(Color(0xFFA9ACB6), Color(0xFF2A2C33)),
    Purple = RoleColors(Color(0xFFC9A7F0), Color(0xFF2B2140)),
    Info = RoleColors(Color(0xFF82AAFF), Color(0xFF22406E)),
    Warn = RoleColors(Color(0xFFF0C36A), Color(0xFF6B4A00)),
)

internal val NetstatLightPalette = NetstatPalette(
    isDark = false,
    ChartBar = Color(0xFFA8BEE0),
    SpinnerTrack = Color(0xFFD3D2DA),
    Screen = Color(0xFFFBFBFE),
    Card = Color(0xFFF3F2F9),
    // The design puts light's containerHigh at #EEEDF4 and its code surface at #0F1420; we ship
    // both at page level and have since the light theme was signed off. Held here so the dark
    // tiers can be right without moving the light ones.
    SurfaceHigh = Color(0xFFFBFBFE),
    CodeSurface = Color(0xFFFBFBFE),
    CardPressed = Color(0xFFEBE9F2),
    Field = Color(0xFFECEBF2),
    SurfaceHover = Color(0xFFEEEDF4),
    ChipBg = Color(0xFFE7E6EE),
    NoticeGrey = Color(0xFFEFEDF2),
    TextPrimary = Color(0xFF1A1B21),
    TextSecondary = Color(0xFF44474E),
    TextTertiary = Color(0xFF5A5D66),
    TextMuted = Color(0xFF74777F),
    TextFaint = Color(0xFF9599A2),
    LineNumber = Color(0xFFC0C3CB),
    TextDisabled = Color(0xFFA9ACB6),
    Accent = Color(0xFF415F91),
    AccentContainer = Color(0xFFD7E3FF),
    OnAccentContainer = Color(0xFF001B3D),
    OnAccentContainerMuted = Color(0xFF3C5070),
    AccentFill = Color(0xFF415F91),
    OnAccentFill = Color.White,
    ErrorFill = Color(0xFFBA1A1A),
    OnErrorFill = Color.White,
    SecureFill = Color(0xFF0F7B3D),
    OnSecureFill = Color.White,
    RequestBlue = Color(0xFF1652C9),
    RequestBlueContainer = Color(0xFFDDE9FF),
    Divider = Color(0xFFE7E6EE),
    DividerStrong = Color(0xFFE3E1E9),
    Outline = Color(0xFFC4C6D0),
    AppBarDivider = Color(0xFFEAE9F0),
    SheetDivider = Color(0xFFECECF2),
    DotSeparator = Color(0xFFB4B7C1),
    Stripe = Color(0xFFD9DAE1),
    ChainRing = Color(0xFFA9ACB6),
    ChainLine = Color(0xFFD3D2DA),
    Scrim = Color(0x5714161E),
    InsetVeil = Color(0x99FFFFFF),
    Error = Color(0xFFBA1A1A),
    ErrorContainer = Color(0xFFFFDAD6),
    ErrorBannerTop = Color(0xFFFBDAD5),
    ErrorBannerBottom = Color(0xFFFDECEA),
    ErrorRowBg = Color(0xFFFCECE9),
    ErrorTile = Color(0xFFF6C9C1),
    ErrorHeroTile = Color(0xFFBA1A1A),
    ErrorBlock = Color(0xFFFBE3E0),
    OnErrorContainer = Color(0xFF8C1D18),
    ErrorTitle = Color(0xFF5A0F0F),
    GraphQlContainer = Color(0xFFEDE6F6),
    Warning = Color(0xFF8A6100),
    WarningRowBg = Color(0xFFFDF0D8),
    WarningDark = Color(0xFF6B4E00),
    WarningContainer = Color(0xFFFBE7C0),
    WarningBanner = Color(0xFFFDF4E3),
    WarningBannerTop = Color(0xFFFBE6BC),
    WarningFill = Color(0xFF8A6100),
    OnWarningFill = Color.White,
    WarningBar = Color(0xFFB8860B),
    SearchHighlight = Color(0xFFFFDF9E),
    BadgeDot = Color(0xFFE5484D),
    CurrentMatchRow = Color(0xFFFFF3D6),
    MatchRow = Color(0x33FFDF9E),
    SecureGreen = Color(0xFF0F7B3D),
    SecureContainer = Color(0xFFDBF3E0),
    SecureDark = Color(0xFF06351C),
    SecureMid = Color(0xFF2C6A45),
    SecureCell = Color(0xFFE9F6EE),
    SuccessBanner = Color(0xFFE4F3E9),
    SuccessTile = Color(0xFFC7E7D2),
    SuccessTitle = Color(0xFF14522F),
    SuccessSubtitle = Color(0xFF3F6B54),
    WarningTile = Color(0xFFF7E2B8),
    SnackBg = Color(0xFF2F3033),
    SnackText = Color(0xFFF2F0F7),
    SnackAction = Color(0xFFAFC6FF),
    SnackCheck = Color(0xFFB8F2C9),
    roles = LightRoles,
    timing = TimingPaletteSet(
        Dns = Color(0xFF7C9CD1),
        Tcp = Color(0xFF3F6FB5),
        Tls = Color(0xFFA98BE0),
        Ttfb = Color(0xFFE0A94C),
        Transfer = Color(0xFF5AB87A),
        Track = Color(0xFFECECF2),
        Inactive = Color(0xFFD6D5DD),
    ),
    code = CodeSyntaxPalette(
        Key = Color(0xFF1652C9),
        StringVal = Color(0xFF0F7B3D),
        Number = Color(0xFFB3541E),
        Bool = Color(0xFF7B3FB5),
        NullVal = Color(0xFFB3541E),
        Punct = Color(0xFF5A5D66),
        Attr = Color(0xFF6B4E9B),
        LineNumber = Color(0xFFC0C3CB),
    ),
)

/**
 * The dark set, transcribed from the design's `8a`–`8f` proofs and the palette table above them —
 * not derived here. Where a value below has no counterpart in that table it follows the rule the
 * table states: *semantic accents get lighter, their containers get darker*, at the same hue.
 *
 * Two of its decisions are the ones easiest to undo by accident:
 *  - **Hairlines are absolute, not relative.** `#2C2E35` is not `#E7E6EE` scaled by the same ratio
 *    as the surfaces around it — a rule that keeps its contrast ratio disappears.
 *  - **Elevation is tint, not shadow**, so the tiers below (`Screen` → `Card` → `SurfaceHigh`) are
 *    the whole separation and nothing gains a border.
 */
internal val NetstatDarkPalette = NetstatPalette(
    isDark = true,
    ChartBar = Color(0xFF4E6EA0),
    SpinnerTrack = Color(0xFF3A3C43),
    Screen = Color(0xFF121318),
    Card = Color(0xFF1E2026),
    SurfaceHigh = Color(0xFF24262D),
    // Below the page, not above it.
    CodeSurface = Color(0xFF0B0F18),
    CardPressed = Color(0xFF282A31),
    Field = Color(0xFF24262D),
    SurfaceHover = Color(0xFF24262D),
    ChipBg = Color(0xFF2A2C33),
    NoticeGrey = Color(0xFF22242B),
    TextPrimary = Color(0xFFE4E2E9),
    TextSecondary = Color(0xFFC6C8D2),
    TextTertiary = Color(0xFFA9ACB6),
    TextMuted = Color(0xFF90939D),
    TextFaint = Color(0xFF7C7F89),
    LineNumber = Color(0xFF575A62),
    TextDisabled = Color(0xFF6A6D76),
    Accent = Color(0xFFAAC7FF),
    // Recessed per the adopted 9b: tag chips, counts and viewer tabs sit at the same weight as the
    // badges beside them instead of a step above, and the accent moves into the text.
    AccentContainer = Color(0xFF1E2C44),
    OnAccentContainer = Color(0xFFAAC7FF),
    OnAccentContainerMuted = Color(0xFF8CA6D4),
    AccentFill = Color(0xFF1E2C44),
    OnAccentFill = Color(0xFFAAC7FF),
    ErrorFill = Color(0xFF4E1512),
    OnErrorFill = Color(0xFFFFB4AB),
    SecureFill = Color(0xFF1F5A3A),
    OnSecureFill = Color(0xFF7ADFA0),
    RequestBlue = Color(0xFF82AAFF),
    RequestBlueContainer = Color(0xFF22406E),
    Divider = Color(0xFF2C2E35),
    DividerStrong = Color(0xFF3A3C43),
    Outline = Color(0xFF8E9099),
    AppBarDivider = Color(0xFF2C2E35),
    SheetDivider = Color(0xFF2C2E35),
    DotSeparator = Color(0xFF52555D),
    Stripe = Color(0xFF3A3C43),
    ChainRing = Color(0xFF6A6D76),
    ChainLine = Color(0xFF3A3C43),
    // 66% black — a dark sheet over a dark screen has no drop shadow to lean on.
    Scrim = Color(0xA8000000),
    InsetVeil = Color(0x40000000),
    Error = Color(0xFFFFB4AB),
    ErrorContainer = Color(0xFF4E1512),
    ErrorBannerTop = Color(0xFF451310),
    ErrorBannerBottom = Color(0xFF2B1512),
    ErrorRowBg = Color(0xFF451310),
    ErrorTile = Color(0xFF6B211C),
    ErrorHeroTile = Color(0xFF6B211C),
    ErrorBlock = Color(0xFF3A1D19),
    OnErrorContainer = Color(0xFFFFB4AB),
    ErrorTitle = Color(0xFFFFE3DF),
    GraphQlContainer = Color(0xFF2B2140),
    Warning = Color(0xFFF0C36A),
    WarningRowBg = Color(0xFF2E2A20),
    WarningDark = Color(0xFFE0C08A),
    WarningContainer = Color(0xFF6B4A00),
    WarningBanner = Color(0xFF2E2A20),
    WarningBannerTop = Color(0xFF43330F),
    WarningFill = Color(0xFF6B4A00),
    OnWarningFill = Color(0xFFF0C36A),
    WarningBar = Color(0xFFD8A63C),
    SearchHighlight = Color(0xFF7A5B14),
    // Not lifted like its neighbours: this one is a fill with 9.5sp white text on it, and the
    // lightened red the rest of the family takes here drops that to 2.9:1. Held at the light
    // theme's own value, which the design already set against white.
    BadgeDot = Color(0xFFE5484D),
    CurrentMatchRow = Color(0xFF3E3113),
    MatchRow = Color(0x33D9A82E),
    SecureGreen = Color(0xFF7ADFA0),
    SecureContainer = Color(0xFF123524),
    SecureDark = Color(0xFFC0EDD2),
    SecureMid = Color(0xFFA6D6B4),
    SecureCell = Color(0xFF16311F),
    SuccessBanner = Color(0xFF123524),
    SuccessTile = Color(0xFF1B3A28),
    SuccessTitle = Color(0xFFC0EDD2),
    SuccessSubtitle = Color(0xFF7ADFA0),
    WarningTile = Color(0xFF6B4A00),
    SnackBg = Color(0xFFE4E2E9),
    SnackText = Color(0xFF1A1B21),
    SnackAction = Color(0xFF415F91),
    SnackCheck = Color(0xFF0F7B3D),
    roles = DarkRoles,
    timing = TimingPaletteSet(
        Dns = Color(0xFF4E6EA0),
        Tcp = Color(0xFF28497A),
        Tls = Color(0xFFA98BE0),
        Ttfb = Color(0xFF6B4A00),
        Transfer = Color(0xFF1E5B36),
        Track = Color(0xFF24262D),
        Inactive = Color(0xFF3A3C43),
    ),
    // The dark syntax set the JSON viewer already shipped, now shared by every code surface
    // (XML, GraphQL, query strings) instead of only the tree. "Syntax hues are unchanged; they
    // were picked on dark to begin with."
    code = CodeSyntaxPalette(
        Key = Color(0xFFCE93D8),
        StringVal = Color(0xFFA5D6A7),
        Number = Color(0xFF90CAF9),
        Bool = Color(0xFFFFCC80),
        NullVal = Color(0xFFBDBDBD),
        Punct = Color(0xFFC4C7CE),
        Attr = Color(0xFFC9A7F0),
        LineNumber = Color(0xFF575A62),
    ),
)

/**
 * The palette in force. `staticCompositionLocalOf` on purpose: the value changes only when the
 * whole theme does, and a static local skips the read-tracking a `compositionLocalOf` would pay
 * for on every one of the several hundred token reads a screen makes.
 */
internal val LocalNetstatPalette = staticCompositionLocalOf { NetstatLightPalette }

/**
 * The tokens of the current theme — `NetstatColors.Card`, exactly as when this was an object.
 *
 * It is a composable getter, so a token cannot be captured into a top-level `val`: doing that
 * would freeze one theme's value into a `SpanStyle` or a `data class` default and leave it there
 * when the theme flips. Where a non-composable helper needs a colour (the syntax highlighters,
 * `highlightSearch`) it takes it as a parameter and the composable resolves it.
 */
internal val NetstatColors: NetstatPalette
    @Composable @ReadOnlyComposable get() = LocalNetstatPalette.current

internal val RolePalette: RolePaletteSet
    @Composable @ReadOnlyComposable get() = LocalNetstatPalette.current.roles

internal val TimingColors: TimingPaletteSet
    @Composable @ReadOnlyComposable get() = LocalNetstatPalette.current.timing

internal val CodeSyntax: CodeSyntaxPalette
    @Composable @ReadOnlyComposable get() = LocalNetstatPalette.current.code

/** Per-HTTP-method badge colors from the design doc's `M` map (+ WS + neutral fallback). */
@Composable
@ReadOnlyComposable
internal fun methodColors(method: String?): RoleColors = with(RolePalette) {
    when (method?.uppercase()) {
        "GET" -> Blue
        "POST" -> Green
        "PUT" -> Amber
        "DELETE" -> Brown
        "PATCH" -> Violet
        "WS", "WEBSOCKET" -> Teal
        else -> Unknown
    }
}

/** Per-status badge colors from the design doc's `S` map. */
@Composable
@ReadOnlyComposable
internal fun statusColors(statusCode: Int?, status: String): RoleColors = when {
    status == "failed" -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    // Interrupted is not an error — where a code did arrive it still describes the response, and
    // only the rows that never got one fall through to neutral alongside the ones in flight.
    status == "in_progress" || statusCode == null -> RolePalette.Neutral
    statusCode in 200..299 -> RoleColors(NetstatColors.SecureGreen, NetstatColors.SecureContainer)
    statusCode in 300..399 -> RolePalette.Warn
    statusCode >= 400 -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    else -> RolePalette.Neutral
}

/**
 * Per-tag chip colors. The design gives each tag its own fg/bg pair (e.g. `orders` teal,
 * `live` amber, `feed` blue); we assign one deterministically from a fixed palette by a stable
 * hash of the tag name, so a given tag always renders the same color.
 */
@Composable
@ReadOnlyComposable
internal fun tagColors(tag: String): RoleColors {
    val palette = RolePalette.tags
    return palette[(tag.hashCode() and 0x7FFFFFFF) % palette.size]
}

/** WebSocket frame direction colors (RECV green, SENT blue). */
@Composable
@ReadOnlyComposable
internal fun wsDirectionColors(direction: String?): RoleColors = when (direction?.lowercase()) {
    "outgoing", "sent", "send" -> RolePalette.Blue
    else -> RolePalette.Green // received
}

/**
 * Near-black ink for anything set on a light fill. Not a palette token: [onFill] is picked from the
 * fill rather than from the theme, so both themes use the same two extremes.
 */
private val FillInk = Color(0xFF15161A)

/**
 * What to set on a surface filled with [fill] — a glyph, a label, a check.
 *
 * **Not the way to put content on an accent.** The design's rule is that a light-theme fill becomes
 * a *container* in dark, never a light fill with dark content on it; [NetstatPalette.AccentFill] /
 * [NetstatPalette.OnAccentFill] and their error and success siblings are how a filled accent is
 * spelled. This is the deliberate exception the same rule names — the single selected control per
 * screen, which keeps the full accent fill and takes a dark glyph (design 9d) — plus the handful of
 * fills that are neither accent nor semantic: the count badge, a disabled slab.
 *
 * For those, deciding from the fill's own luminance is what keeps them legible in both themes
 * without the call site having to know which one it woke up in. A hardcoded `Color.White` was right
 * only while every fill it sat on happened to be dark.
 */
internal fun onFill(fill: Color): Color = if (fill.luminance() > 0.5f) FillInk else Color.White

/** Corner radii from the doc's "rounded" shape set. */
internal object NetstatShapes {
    val Chip = RoundedCornerShape(8.dp)
    val Field = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(16.dp)

    /** The design's elevated / accent surfaces: the search FAB, the floating search cards, the sheet's apply button. */
    val Floating = RoundedCornerShape(18.dp)
    val Screen = RoundedCornerShape(22.dp)
}
