package aam.netstat.internal.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Design tokens for the Netstat inspector UI, transcribed from the `Netstat.dc.html`
 * Claude Design doc (Material 3 light theme, blue accent). This is the single source
 * of truth for the palette; [NetstatTheme] maps the relevant subset onto the M3
 * [androidx.compose.material3.ColorScheme] and the custom components read the rest
 * directly.
 */
internal object NetstatColors {
    /** Histogram bar, non-peak — the frame-rate chart of 2r. */
    val ChartBar = Color(0xFFA8BEE0)
    /** Track behind an indeterminate progress ring — "no frames yet" on 2s. */
    val SpinnerTrack = Color(0xFFD3D2DA)
    // Surfaces
    val Screen = Color(0xFFFBFBFE)
    val Card = Color(0xFFF3F2F9)
    val CardPressed = Color(0xFFEBE9F2)
    val Field = Color(0xFFECEBF2)
    val SurfaceHover = Color(0xFFEEEDF4)
    val ChipBg = Color(0xFFE7E6EE)
    val NoticeGrey = Color(0xFFEFEDF2) // neutral info strip (2g "search unavailable")

    // Text tiers (primary → faint)
    val TextPrimary = Color(0xFF1A1B21)
    val TextSecondary = Color(0xFF44474E)
    val TextTertiary = Color(0xFF5A5D66)
    val TextMuted = Color(0xFF74777F)
    val TextFaint = Color(0xFF9599A2)
    val LineNumber = Color(0xFFC0C3CB)

    // Accent (blue)
    val Accent = Color(0xFF415F91)
    val AccentContainer = Color(0xFFD7E3FF)
    val OnAccentContainer = Color(0xFF001B3D)
    /** Subtitle sitting on an accent container — the "View all N frames" card of 1m. */
    val OnAccentContainerMuted = Color(0xFF3C5070)

    // Info blue (request drills, content-type pills, WS "text" chips)
    val RequestBlue = Color(0xFF1652C9)
    val RequestBlueContainer = Color(0xFFDDE9FF)

    // Dividers / hairlines
    val Divider = Color(0xFFE7E6EE)
    val DividerStrong = Color(0xFFE3E1E9)
    val Outline = Color(0xFFC4C6D0)
    val AppBarDivider = Color(0xFFEAE9F0)
    val SheetDivider = Color(0xFFECECF2)
    val DotSeparator = Color(0xFFB4B7C1)

    // Error / failure
    val Error = Color(0xFFBA1A1A)
    val ErrorContainer = Color(0xFFFFDAD6)
    val ErrorBannerTop = Color(0xFFFBDAD5)
    val ErrorBannerBottom = Color(0xFFFDECEA)
    val ErrorRowBg = Color(0xFFFCECE9)
    /** Icon tile on a pale error card — the 34dp warning tile of 2t/2z. */
    val ErrorTile = Color(0xFFF6C9C1)
    /** Mono code block on an error card — the close-code block of 2t. */
    val ErrorBlock = Color(0xFFFBE3E0)
    val OnErrorContainer = Color(0xFF8C1D18)
    val ErrorTitle = Color(0xFF5A0F0F)

    /** GraphQL's purple container, paired with [CodeSyntax.Attr] — the GQL chip (3c), the operation
     *  badge (3f), the `graphql` body pill (3g) and the graphql-ws message chips (3k). */
    val GraphQlContainer = Color(0xFFEDE6F6)

    /** Pale green info row — design 3L's "Stream opened · GET … · 200 OK" footer. */
    val StreamOpenBg = Color(0xFFF0F4EF)
    val StreamOpenText = Color(0xFF2F5741)

    // Warning / amber (3xx, redacted values, expiring certificates)
    val Warning = Color(0xFF8A6100)
    /** Amber strip inside a list card — 3c's "2 errors · UNAUTHENTICATED". */
    val WarningRowBg = Color(0xFFFDF0D8)
    val WarningDark = Color(0xFF6B4E00)
    val WarningContainer = Color(0xFFFBE7C0)
    val WarningBanner = Color(0xFFFDF4E3)
    val WarningBar = Color(0xFFB8860B)

    // Accent glyphs
    val ActivityPulse = Color(0xFFC0342B)
    val SearchHighlight = Color(0xFFFFDF9E)
    val BadgeDot = Color(0xFFE5484D)

    // Row tints for search matches in code surfaces
    val CurrentMatchRow = Color(0xFFFFF3D6)
    val MatchRow = Color(0x33FFDF9E)

    // Secure / TLS success
    val SecureGreen = Color(0xFF0F7B3D)
    val SecureContainer = Color(0xFFDBF3E0)
    val SecureDark = Color(0xFF06351C)
    val SecureMid = Color(0xFF2C6A45)
    val SecureCell = Color(0xFFE9F6EE)
}

/** A foreground/background pair for a colored pill (method badge, status badge, tag). */
internal data class RoleColors(val content: Color, val container: Color)

/**
 * The design doc's recurring fg/bg chip pairs, named once. [methodColors], [statusColors],
 * [tagColors] and [wsDirectionColors] all draw from this palette; screens needing a specific
 * pair (WS RECV green chip, neutral chip, cookie brown) reference it directly instead of
 * re-declaring the hexes.
 */
internal object RolePalette {
    val Blue = RoleColors(Color(0xFF43608F), Color(0xFFE7ECF6)) // GET / WS sent / feed tag
    val Green = RoleColors(Color(0xFF3F6B54), Color(0xFFE7F0EA)) // POST / WS received / success chip
    val Amber = RoleColors(Color(0xFF7A6636), Color(0xFFF2ECDF)) // PUT / cookies / live tag
    val Brown = RoleColors(Color(0xFF6E6156), Color(0xFFEFEBE8)) // DELETE
    val Violet = RoleColors(Color(0xFF5E5182), Color(0xFFEDE8F4)) // PATCH
    val Teal = RoleColors(Color(0xFF35696B), Color(0xFFE1EFEF)) // WS / orders tag
    val Neutral = RoleColors(Color(0xFF5A5D66), Color(0xFFE3E1E9)) // pending / unknown / count chips
    val Muted = RoleColors(NetstatColors.TextTertiary, NetstatColors.ChipBg) // cookie attributes (1u)
    val Purple = RoleColors(CodeSyntax.Attr, NetstatColors.GraphQlContainer) // GraphQL (3c/3f/3g/3k)
    val Info = RoleColors(NetstatColors.RequestBlue, NetstatColors.RequestBlueContainer)
    val Warn = RoleColors(NetstatColors.Warning, NetstatColors.WarningContainer)
}

/** Per-HTTP-method badge colors from the design doc's `M` map (+ WS + neutral fallback). */
internal fun methodColors(method: String?): RoleColors = when (method?.uppercase()) {
    "GET" -> RolePalette.Blue
    "POST" -> RolePalette.Green
    "PUT" -> RolePalette.Amber
    "DELETE" -> RolePalette.Brown
    "PATCH" -> RolePalette.Violet
    "WS", "WEBSOCKET" -> RolePalette.Teal
    else -> RoleColors(Color(0xFF5A5D66), Color(0xFFECEBF1)) // HEAD/OPTIONS/unknown
}

/** Per-status badge colors from the design doc's `S` map. */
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
private val tagPalette: List<RoleColors> = listOf(
    RolePalette.Blue,
    RolePalette.Teal,
    RolePalette.Amber,
    RolePalette.Green,
    RolePalette.Violet,
    RolePalette.Brown,
)

internal fun tagColors(tag: String): RoleColors =
    tagPalette[(tag.hashCode() and 0x7FFFFFFF) % tagPalette.size]

/** WebSocket frame direction colors (RECV green, SENT blue). */
internal fun wsDirectionColors(direction: String?): RoleColors = when (direction?.lowercase()) {
    "outgoing", "sent", "send" -> RolePalette.Blue
    else -> RolePalette.Green // received
}

/** Per-phase timing segment colors + the neutral track/inactive greys of the timing bars. */
internal object TimingColors {
    val Dns = Color(0xFF7C9CD1)
    val Tcp = Color(0xFF3F6FB5)
    val Tls = Color(0xFFA98BE0)
    val Ttfb = Color(0xFFE0A94C)
    val Transfer = Color(0xFF5AB87A)
    val Track = Color(0xFFECECF2)
    val Inactive = Color(0xFFD6D5DD)
}

/** JSON/code syntax palette (light) matching the design doc's highlighted samples. */
internal object CodeSyntax {
    val Key = Color(0xFF1652C9)
    val StringVal = Color(0xFF0F7B3D)
    val Number = Color(0xFFB3541E)
    val Bool = Color(0xFF7B3FB5)
    val NullVal = Color(0xFFB3541E)
    val Punct = Color(0xFF5A5D66)
    val Attr = Color(0xFF6B4E9B) // XML attributes, form keys, query-parameter names
    val LineNumber = Color(0xFFC0C3CB)
}

/** Corner radii from the doc's "rounded" shape set. */
internal object NetstatShapes {
    val Chip = RoundedCornerShape(8.dp)
    val Field = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(16.dp)

    /** The design's elevated / accent surfaces: the search FAB, the floating search cards, the sheet's apply button. */
    val Floating = RoundedCornerShape(18.dp)
    val Screen = RoundedCornerShape(22.dp)
}
