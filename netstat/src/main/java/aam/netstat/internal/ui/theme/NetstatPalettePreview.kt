package aam.netstat.internal.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The two palettes, token by token, so the derived dark set can be read against the light one it
 * came from. Every row that shows text draws it on the surface it is meant for — a token that is
 * only legible against the wrong background shows up here rather than on a device.
 */
@Preview(name = "Palette · light", heightDp = 1500, widthDp = 340)
@Composable
private fun NetstatPaletteLightPreview() = PaletteSheet(dark = false)

@Preview(name = "Palette · dark", heightDp = 1500, widthDp = 340)
@Composable
private fun NetstatPaletteDarkPreview() = PaletteSheet(dark = true)

@Composable
private fun PaletteSheet(dark: Boolean) {
    NetstatTheme(darkTheme = dark) {
        val c = NetstatColors
        Column(
            Modifier
                .background(c.Screen)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Group("Surfaces")
            Swatch("Screen", c.Screen)
            Swatch("Card", c.Card)
            Swatch("SurfaceHigh", c.SurfaceHigh)
            Swatch("CodeSurface", c.CodeSurface)
            Swatch("CardPressed", c.CardPressed)
            Swatch("Field", c.Field)
            Swatch("ChipBg", c.ChipBg)
            Swatch("NoticeGrey", c.NoticeGrey)

            Group("Text tiers")
            OnCard("TextPrimary", c.TextPrimary)
            OnCard("TextSecondary", c.TextSecondary)
            OnCard("TextTertiary", c.TextTertiary)
            OnCard("TextMuted", c.TextMuted)
            OnCard("TextFaint", c.TextFaint)
            OnCard("LineNumber", c.LineNumber)
            OnCard("TextDisabled", c.TextDisabled)

            Group("Accent")
            Pair_("Accent on screen", c.Accent, c.Screen)
            Pair_("filled accent", c.OnAccentFill, c.AccentFill)
            Pair_("filled error", c.OnErrorFill, c.ErrorFill)
            Pair_("filled secure", c.OnSecureFill, c.SecureFill)
            Pair_("OnAccentContainer", c.OnAccentContainer, c.AccentContainer)
            Pair_("OnAccentContainerMuted", c.OnAccentContainerMuted, c.AccentContainer)
            Pair_("RequestBlue", c.RequestBlue, c.RequestBlueContainer)

            Group("Lines")
            Swatch("Divider", c.Divider)
            Swatch("DividerStrong", c.DividerStrong)
            Swatch("Outline", c.Outline)
            Swatch("SheetDivider", c.SheetDivider)
            Swatch("DotSeparator", c.DotSeparator)
            Swatch("Stripe", c.Stripe)

            Group("Error")
            Pair_("Error", c.Error, c.ErrorRowBg)
            Pair_("OnErrorContainer", c.OnErrorContainer, c.ErrorContainer)
            Pair_("ErrorTitle", c.ErrorTitle, c.ErrorRowBg)
            Swatch("ErrorTile", c.ErrorTile)
            Pair_("OnErrorFill", c.OnErrorFill, c.ErrorHeroTile)
            Swatch("ErrorBlock", c.ErrorBlock)

            Group("Warning")
            Pair_("Warning", c.Warning, c.WarningBanner)
            Pair_("OnWarningFill", c.OnWarningFill, c.WarningFill)
            Pair_("WarningDark", c.WarningDark, c.WarningBannerTop)
            Pair_("WarningDark", c.WarningDark, c.WarningRowBg)
            Swatch("WarningContainer", c.WarningContainer)
            Swatch("WarningTile", c.WarningTile)
            Swatch("WarningBar", c.WarningBar)

            Group("Secure")
            Pair_("SecureGreen", c.SecureGreen, c.SecureContainer)
            Pair_("SecureDark", c.SecureDark, c.SecureCell)
            Pair_("SecureMid", c.SecureMid, c.SecureCell)
            Pair_("SuccessTitle", c.SuccessTitle, c.SuccessBanner)
            Pair_("SuccessSubtitle", c.SuccessSubtitle, c.SuccessBanner)
            Swatch("SuccessTile", c.SuccessTile)

            Group("Search / glyphs")
            Pair_("on SearchHighlight", c.TextPrimary, c.SearchHighlight)
            Pair_("on CurrentMatchRow", c.TextPrimary, c.CurrentMatchRow)
            Swatch("BadgeDot", c.BadgeDot)

            Group("Snackbar")
            Pair_("SnackText", c.SnackText, c.SnackBg)
            Pair_("SnackAction", c.SnackAction, c.SnackBg)
            Pair_("SnackCheck", c.SnackCheck, c.SnackBg)

            Group("Roles")
            with(RolePalette) {
                Pair_("Blue", Blue.content, Blue.container)
                Pair_("Green", Green.content, Green.container)
                Pair_("Amber", Amber.content, Amber.container)
                Pair_("Brown", Brown.content, Brown.container)
                Pair_("Violet", Violet.content, Violet.container)
                Pair_("Teal", Teal.content, Teal.container)
                Pair_("Neutral", Neutral.content, Neutral.container)
                Pair_("Purple", Purple.content, Purple.container)
                Pair_("Info", Info.content, Info.container)
                Pair_("Warn", Warn.content, Warn.container)
            }

            Group("Timing")
            with(TimingColors) {
                Swatch("Dns", Dns)
                Swatch("Tcp", Tcp)
                Swatch("Tls", Tls)
                Swatch("Ttfb", Ttfb)
                Swatch("Transfer", Transfer)
                Swatch("Track", Track)
                Swatch("Inactive", Inactive)
            }

            Group("Code")
            with(CodeSyntax) {
                OnCode("Key", Key)
                OnCode("StringVal", StringVal)
                OnCode("Number", Number)
                OnCode("Bool", Bool)
                OnCode("NullVal", NullVal)
                OnCode("Punct", Punct)
                OnCode("Attr", Attr)
                OnCode("LineNumber", LineNumber)
            }
        }
    }
}

@Composable
private fun Group(name: String) {
    Text(
        name.uppercase(),
        style = NetstatType.SectionLabel,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

/** A fill with no text on it — read the chip, not the contrast. */
@Composable
private fun Swatch(name: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 46.dp, height = 20.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(color),
        )
        Text(name, style = NetstatType.Meta.copy(fontSize = 11.sp), modifier = Modifier.padding(start = 8.dp))
    }
}

/** A text tier, shown on the card it is normally set on. */
@Composable
private fun OnCard(name: String, color: Color) = Pair_(name, color, NetstatColors.Card)

/** A syntax colour, shown on the code surface. */
@Composable
private fun OnCode(name: String, color: Color) = Pair_(name, color, NetstatColors.Screen)

/** Content over its container — the pairing the token is actually used in. */
@Composable
private fun Pair_(name: String, content: Color, container: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(150.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Text("Sample 200", style = NetstatType.Meta.copy(fontSize = 11.sp, color = content))
        }
        Text(name, style = NetstatType.Meta.copy(fontSize = 11.sp), modifier = Modifier.padding(start = 8.dp))
    }
}
