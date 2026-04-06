package aam.netstat.internal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

internal val StatusGreen = Color(0xFF4CAF50)
internal val StatusYellow = Color(0xFFFFC107)
internal val StatusRed = Color(0xFFF44336)
internal val StatusGray = Color(0xFF9E9E9E)
internal val StatusFailed = Color(0xFFE65100)

internal val CodeFontFamily = FontFamily.Monospace

private val DarkColorScheme = darkColorScheme()
private val LightColorScheme = lightColorScheme()

@Composable
internal fun NetstatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content,
    )
}
