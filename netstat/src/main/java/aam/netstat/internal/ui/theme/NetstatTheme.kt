package aam.netstat.internal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Legacy status constant — the overlay bubble's error dot, drawn outside the Netstat theme
// (it lives in the host app's composition, so it cannot read the palette).
internal val StatusRed = Color(0xFFBA1A1A)

// CodeFontFamily now lives in Type.kt (bundled JetBrains Mono).

/**
 * Maps a [NetstatPalette] onto the M3 scheme. Both themes are built from the same call, so a
 * token that moves in [NetstatDarkPalette] moves here too instead of drifting out of step with
 * the components that read the palette directly.
 */
private fun colorSchemeFor(p: NetstatPalette) = if (p.isDark) {
    darkColorScheme(
        primary = p.Accent,
        onPrimary = Color(0xFF0A305F),
        primaryContainer = p.AccentContainer,
        onPrimaryContainer = p.OnAccentContainer,
        secondary = p.Accent,
        onSecondary = Color(0xFF0A305F),
        secondaryContainer = p.AccentContainer,
        onSecondaryContainer = p.OnAccentContainer,
        tertiary = p.TextTertiary,
        background = p.Screen,
        onBackground = p.TextPrimary,
        surface = p.Screen,
        onSurface = p.TextPrimary,
        surfaceVariant = p.Card,
        onSurfaceVariant = p.TextSecondary,
        surfaceContainerLowest = Color(0xFF0D0E12),
        surfaceContainerLow = p.Screen,
        surfaceContainer = p.Card,
        surfaceContainerHigh = p.Card,
        surfaceContainerHighest = p.CardPressed,
        outline = p.Outline,
        outlineVariant = p.Divider,
        error = p.Error,
        onError = Color(0xFF690005),
        errorContainer = p.ErrorContainer,
        onErrorContainer = p.OnErrorContainer,
        scrim = Color.Black,
    )
} else {
    lightColorScheme(
        primary = p.Accent,
        onPrimary = Color.White,
        primaryContainer = p.AccentContainer,
        onPrimaryContainer = p.OnAccentContainer,
        secondary = p.Accent,
        onSecondary = Color.White,
        secondaryContainer = p.AccentContainer,
        onSecondaryContainer = p.OnAccentContainer,
        tertiary = p.TextTertiary,
        background = p.Screen,
        onBackground = p.TextPrimary,
        surface = p.Screen,
        onSurface = p.TextPrimary,
        surfaceVariant = p.Card,
        onSurfaceVariant = p.TextSecondary,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = p.Screen,
        surfaceContainer = p.Card,
        surfaceContainerHigh = p.Card,
        surfaceContainerHighest = p.CardPressed,
        outline = p.Outline,
        outlineVariant = p.Divider,
        error = p.Error,
        onError = Color.White,
        errorContainer = p.ErrorContainer,
        onErrorContainer = p.OnErrorContainer,
        scrim = Color.Black,
    )
}

private val NetstatLightColorScheme = colorSchemeFor(NetstatLightPalette)
private val NetstatDarkColorScheme = colorSchemeFor(NetstatDarkPalette)

private val NetstatShapeScheme = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun NetstatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) NetstatDarkPalette else NetstatLightPalette
    CompositionLocalProvider(
        LocalNetstatPalette provides palette,
        LocalNetstatType provides netstatTypeFor(palette),
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) NetstatDarkColorScheme else NetstatLightColorScheme,
            typography = NetstatTypography,
            shapes = NetstatShapeScheme,
            content = content,
        )
    }
}
