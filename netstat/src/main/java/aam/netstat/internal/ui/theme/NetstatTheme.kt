package aam.netstat.internal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Legacy status constants — still referenced by the not-yet-restyled Phase B screens
// (TLS components, WebSocket frame). Prefer NetstatColors / statusColors() in new code.
internal val StatusGreen = Color(0xFF0F7B3D)
internal val StatusYellow = Color(0xFF8A6100)
internal val StatusRed = Color(0xFFBA1A1A)
internal val StatusGray = Color(0xFF5A5D66)
internal val StatusFailed = Color(0xFFBA1A1A)

// CodeFontFamily now lives in Type.kt (bundled JetBrains Mono).

private val NetstatLightColorScheme = lightColorScheme(
    primary = NetstatColors.Accent,
    onPrimary = Color.White,
    primaryContainer = NetstatColors.AccentContainer,
    onPrimaryContainer = NetstatColors.OnAccentContainer,
    secondary = NetstatColors.Accent,
    onSecondary = Color.White,
    secondaryContainer = NetstatColors.AccentContainer,
    onSecondaryContainer = NetstatColors.OnAccentContainer,
    tertiary = NetstatColors.TextTertiary,
    background = NetstatColors.Screen,
    onBackground = NetstatColors.TextPrimary,
    surface = NetstatColors.Screen,
    onSurface = NetstatColors.TextPrimary,
    surfaceVariant = NetstatColors.Card,
    onSurfaceVariant = NetstatColors.TextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = NetstatColors.Screen,
    surfaceContainer = NetstatColors.Card,
    surfaceContainerHigh = NetstatColors.Card,
    surfaceContainerHighest = NetstatColors.CardPressed,
    outline = NetstatColors.Outline,
    outlineVariant = NetstatColors.Divider,
    error = NetstatColors.Error,
    onError = Color.White,
    errorContainer = NetstatColors.ErrorContainer,
    onErrorContainer = NetstatColors.OnErrorContainer,
    scrim = Color.Black,
)

// Light-first: dark is a derived fallback (the design doc specifies light only).
private val NetstatDarkColorScheme = darkColorScheme(
    primary = Color(0xFFAAC7FF),
    primaryContainer = Color(0xFF284777),
    onPrimaryContainer = NetstatColors.AccentContainer,
)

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
    MaterialTheme(
        colorScheme = if (darkTheme) NetstatDarkColorScheme else NetstatLightColorScheme,
        typography = NetstatTypography,
        shapes = NetstatShapeScheme,
        content = content,
    )
}
