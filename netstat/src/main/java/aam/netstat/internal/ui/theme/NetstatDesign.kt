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
    // Surfaces
    val Screen = Color(0xFFFBFBFE)
    val Card = Color(0xFFF3F2F9)
    val CardPressed = Color(0xFFEBE9F2)
    val Field = Color(0xFFECEBF2)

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

    // Dividers / hairlines
    val Divider = Color(0xFFE7E6EE)
    val DividerStrong = Color(0xFFE3E1E9)
    val Outline = Color(0xFFC4C6D0)

    // Error / failure
    val Error = Color(0xFFBA1A1A)
    val ErrorContainer = Color(0xFFFFDAD6)
    val ErrorBannerTop = Color(0xFFFBDAD5)
    val ErrorBannerBottom = Color(0xFFFDECEA)
    val ErrorRowBg = Color(0xFFFCECE9)
    val OnErrorContainer = Color(0xFF8C1D18)
    val ErrorTitle = Color(0xFF5A0F0F)

    // Accent glyphs
    val ActivityPulse = Color(0xFFC0342B)
    val SearchHighlight = Color(0xFFFFDF9E)
    val BadgeDot = Color(0xFFE5484D)

    // Secure / TLS success (kept here for Phase B)
    val SecureGreen = Color(0xFF0F7B3D)
    val SecureContainer = Color(0xFFDBF3E0)
}

/** A foreground/background pair for a colored pill (method badge, status badge, tag). */
internal data class RoleColors(val content: Color, val container: Color)

/** Per-HTTP-method badge colors from the design doc's `M` map (+ WS + neutral fallback). */
internal fun methodColors(method: String?): RoleColors = when (method?.uppercase()) {
    "GET" -> RoleColors(Color(0xFF43608F), Color(0xFFE7ECF6))
    "POST" -> RoleColors(Color(0xFF3F6B54), Color(0xFFE7F0EA))
    "PUT" -> RoleColors(Color(0xFF7A6636), Color(0xFFF2ECDF))
    "DELETE" -> RoleColors(Color(0xFF6E6156), Color(0xFFEFEBE8))
    "PATCH" -> RoleColors(Color(0xFF5E5182), Color(0xFFEDE8F4))
    "WS", "WEBSOCKET" -> RoleColors(Color(0xFF35696B), Color(0xFFE1EFEF))
    else -> RoleColors(Color(0xFF5A5D66), Color(0xFFECEBF1)) // HEAD/OPTIONS/unknown
}

/** Per-status badge colors from the design doc's `S` map. */
internal fun statusColors(statusCode: Int?, status: String): RoleColors = when {
    status == "failed" -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    status == "in_progress" || statusCode == null ->
        RoleColors(Color(0xFF5A5D66), Color(0xFFE3E1E9))
    statusCode in 200..299 -> RoleColors(Color(0xFF0F7B3D), Color(0xFFDBF3E0))
    statusCode in 300..399 -> RoleColors(Color(0xFF8A6100), Color(0xFFFBE7C0))
    statusCode >= 400 -> RoleColors(NetstatColors.Error, NetstatColors.ErrorContainer)
    else -> RoleColors(Color(0xFF5A5D66), Color(0xFFE3E1E9))
}

/**
 * Per-tag chip colors. The design gives each tag its own fg/bg pair (e.g. `orders` teal,
 * `live` amber, `feed` blue); we assign one deterministically from a fixed palette by a stable
 * hash of the tag name, so a given tag always renders the same color.
 */
private val tagPalette: List<RoleColors> = listOf(
    RoleColors(Color(0xFF43608F), Color(0xFFE7ECF6)), // blue  (feed)
    RoleColors(Color(0xFF35696B), Color(0xFFE1EFEF)), // teal  (orders)
    RoleColors(Color(0xFF7A6636), Color(0xFFF2ECDF)), // amber (live)
    RoleColors(Color(0xFF3F6B54), Color(0xFFE7F0EA)), // green
    RoleColors(Color(0xFF5E5182), Color(0xFFEDE8F4)), // violet
    RoleColors(Color(0xFF6E6156), Color(0xFFEFEBE8)), // brown
)

internal fun tagColors(tag: String): RoleColors =
    tagPalette[(tag.hashCode() and 0x7FFFFFFF) % tagPalette.size]

/** WebSocket frame direction colors (RECV green, SENT blue). */
internal fun wsDirectionColors(direction: String?): RoleColors = when (direction?.lowercase()) {
    "outgoing", "sent", "send" -> RoleColors(Color(0xFF43608F), Color(0xFFE7ECF6))
    else -> RoleColors(Color(0xFF3F6B54), Color(0xFFE7F0EA)) // received
}

/** Per-phase timing segment colors (kept for the Phase B timing breakdown). */
internal object TimingColors {
    val Dns = Color(0xFF7C9CD1)
    val Tcp = Color(0xFF3F6FB5)
    val Tls = Color(0xFFA98BE0)
    val Ttfb = Color(0xFFE0A94C)
    val Transfer = Color(0xFF5AB87A)
}

/** JSON/code syntax palette (light) matching the design doc's highlighted samples. */
internal object CodeSyntax {
    val Key = Color(0xFF1652C9)
    val StringVal = Color(0xFF0F7B3D)
    val Number = Color(0xFFB3541E)
    val Bool = Color(0xFF7B3FB5)
    val NullVal = Color(0xFFB3541E)
    val Punct = Color(0xFF5A5D66)
    val LineNumber = Color(0xFFC0C3CB)
}

/** Corner radii from the doc's "rounded" shape set. */
internal object NetstatShapes {
    val Chip = RoundedCornerShape(8.dp)
    val Card = RoundedCornerShape(16.dp)
    val Screen = RoundedCornerShape(22.dp)
}
