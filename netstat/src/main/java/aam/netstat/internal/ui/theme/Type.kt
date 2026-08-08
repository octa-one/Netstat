package aam.netstat.internal.ui.theme

import aam.netstat.R
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography for the Netstat inspector UI.
 *
 * The design uses Roboto (the Android system default sans) for all UI text and
 * JetBrains Mono for every technical token — status codes, sizes, durations, URLs,
 * headers and JSON. JetBrains Mono ships bundled in `res/font`.
 */
internal val RobotoFamily = FontFamily.Default

internal val MonoFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * The mono family used throughout the code/technical surfaces. Historically this
 * pointed at [FontFamily.Monospace]; it now resolves to bundled JetBrains Mono so
 * every existing usage (JSON viewer, renderers, headers, key/value rows) upgrades
 * without further changes.
 */
internal val CodeFontFamily: FontFamily = MonoFamily

internal val NetstatTypography: Typography = Typography().run {
    copy(
        titleLarge = titleLarge.copy(fontFamily = RobotoFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium),
        titleMedium = titleMedium.copy(fontFamily = RobotoFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium),
        titleSmall = titleSmall.copy(fontFamily = RobotoFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.copy(fontFamily = RobotoFamily, fontSize = 15.sp),
        bodyMedium = bodyMedium.copy(fontFamily = RobotoFamily, fontSize = 14.sp),
        bodySmall = bodySmall.copy(fontFamily = RobotoFamily, fontSize = 12.5.sp),
        labelLarge = labelLarge.copy(fontFamily = RobotoFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.copy(fontFamily = RobotoFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        labelSmall = TextStyle(fontFamily = RobotoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
}
