package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


/** Tone of a [StateBanner] — the palette behind it is resolved by [colors]. */
internal enum class BannerTone { Success, Warning, Error, Neutral }

/**
 * Colors for the container, the status dot ([accent]), the pale icon tile ([iconBox]) with its
 * darker glyph ([iconTint]), and the title/subtitle text.
 *
 * The icon tile is *pale container + dark glyph*, not solid accent + white glyph — the design
 * reserves the saturated fill for the dot variant.
 */
@Immutable
internal class BannerColors(
    val container: Color,
    val accent: Color,
    val iconBox: Color,
    val iconTint: Color,
    val title: Color,
    val subtitle: Color,
    /** Fill of the optional mono detail block. */
    val detailBlock: Color,
)

@Composable
@ReadOnlyComposable
internal fun BannerTone.colors(): BannerColors = when (this) {
    BannerTone.Success -> BannerColors(
        container = NetstatColors.SuccessBanner,
        accent = NetstatColors.SecureGreen,
        iconBox = NetstatColors.SuccessTile,
        iconTint = NetstatColors.SecureGreen,
        title = NetstatColors.SuccessTitle,
        subtitle = NetstatColors.SuccessSubtitle,
        detailBlock = NetstatColors.SuccessTile,
    )
    BannerTone.Warning -> BannerColors(
        container = NetstatColors.WarningBanner,
        accent = NetstatColors.Warning,
        iconBox = NetstatColors.WarningTile,
        iconTint = NetstatColors.WarningDark,
        title = NetstatColors.WarningDark,
        subtitle = NetstatColors.Warning,
        detailBlock = NetstatColors.WarningTile,
    )
    // A finished state that is neither good nor bad news — a socket that closed normally. Card
    // surface with the neutral role's tile, and the muted dot the connection screen uses for it.
    BannerTone.Neutral -> BannerColors(
        container = NetstatColors.Card,
        accent = NetstatColors.TextMuted,
        iconBox = RolePalette.Neutral.container,
        iconTint = RolePalette.Neutral.content,
        title = NetstatColors.TextPrimary,
        subtitle = NetstatColors.TextTertiary,
        detailBlock = RolePalette.Neutral.container,
    )
    BannerTone.Error -> BannerColors(
        container = NetstatColors.ErrorRowBg,
        accent = NetstatColors.Error,
        iconBox = NetstatColors.ErrorTile,
        iconTint = NetstatColors.OnErrorContainer,
        title = NetstatColors.OnErrorContainer,
        subtitle = NetstatColors.Error,
        detailBlock = NetstatColors.ErrorBlock,
    )
}

/**
 * The compact status banner shared by the WS connection states (2s/2t/2r) and the
 * certificate-status cards (1v/2y/2z/3a): tinted 16dp card, a glowing status dot
 * (or a 34dp icon tile when [icon] is given), 13.5sp Medium title, 11.5sp mono subtitle.
 */
@Composable
internal fun StateBanner(
    tone: BannerTone,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    /** Mono block under the banner — the close code and error of a failed socket (2t). */
    detailLines: List<String> = emptyList(),
) {
    val c = tone.colors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .netstatCardSurface(c.container)
            .padding(CardActionPadding),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (icon != null) {
            IconTile(icon, tint = c.iconTint, background = c.iconBox, size = IconTileSize.Banner)
        } else {
            Box(
                Modifier
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(c.accent.copy(alpha = 0.18f))
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(c.accent),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = NetstatType.CardTitle.copy(fontSize = 13.5.sp, color = c.title))
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(subtitle, style = NetstatType.Meta.copy(fontSize = 11.5.sp, color = c.subtitle))
            }
        }
    }
    if (detailLines.isNotEmpty()) {
        Text(
            detailLines.joinToString("\n"),
            style = NetstatType.Meta.copy(fontSize = 12.sp, lineHeight = 18.5.sp, color = c.title),
            modifier = Modifier
                .fillMaxWidth()
                .clip(NetstatShapes.Chip)
                .background(c.detailBlock)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
    }
}

/** Tone of a [BodyNoticeBanner]: the tinted strip, its icon and its text color. */
internal enum class NoticeTone { Warning, Neutral }

@Immutable
internal class NoticeColors(val container: Color, val accent: Color, val text: Color)

@Composable
@ReadOnlyComposable
internal fun NoticeTone.colors(): NoticeColors = when (this) {
    NoticeTone.Warning -> NoticeColors(
        NetstatColors.WarningBanner,
        NetstatColors.Warning,
        NetstatColors.WarningDark,
    )
    NoticeTone.Neutral -> NoticeColors(
        NetstatColors.NoticeGrey,
        NetstatColors.TextTertiary,
        NetstatColors.TextSecondary,
    )
}

/**
 * The inline notice strip inside the body card (2f "too large for the JSON tree", 2g "search is
 * not available for binary content"): a hairline, then a tinted 11x14 row with a 16dp icon and
 * wrapped Roboto 12 copy.
 */
@Composable
internal fun BodyNoticeBanner(
    tone: NoticeTone,
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    val c = tone.colors()
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Row(
            modifier = Modifier.fillMaxWidth().background(c.container).padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(icon, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
            Text(
                text,
                style = NetstatType.Body.copy(fontSize = 12.sp, lineHeight = 17.5.sp, color = c.text),
            )
        }
    }
}

/**
 * Centered empty-state hint (2v search-no-matches, 2w filters-match-nothing, and future
 * empty states): 64dp radius-20 icon tile, 17sp Medium title, 13.5sp muted body, and an
 * optional 44dp accent-container CTA.
 */
@Composable
internal fun NetstatEmptyHint(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    ctaLabel: String? = null,
    onCta: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(horizontal = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(NetstatColors.Card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = NetstatColors.TextFaint, modifier = Modifier.size(30.dp))
        }
        Text(
            title,
            style = NetstatType.ScreenTitle.copy(fontSize = 17.sp),
            textAlign = TextAlign.Center,
        )
        Text(
            body,
            style = NetstatType.Body.copy(fontSize = 13.5.sp, lineHeight = 21.sp, color = NetstatColors.TextMuted),
            textAlign = TextAlign.Center,
        )
        if (ctaLabel != null && onCta != null) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .height(44.dp)
                    .clip(NetstatShapes.Screen)
                    .background(NetstatColors.AccentContainer)
                    .clickable(onClick = onCta)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    ctaLabel,
                    style = NetstatType.Action.copy(fontSize = 13.5.sp, color = NetstatColors.OnAccentContainer),
                )
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StateBannerPreview() {
    NetstatTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StateBanner(BannerTone.Warning, "Connecting…", subtitle = "handshake sent 09:41:02")
            StateBanner(BannerTone.Success, "Connected", subtitle = "opened 09:41:02 · 1m 12s")
            StateBanner(
                BannerTone.Error,
                "Connection failed",
                subtitle = "never reached 101",
                icon = Icons.Default.Warning,
            )
            StateBanner(
                BannerTone.Success,
                "Certificate valid",
                subtitle = "34 days remaining",
                icon = Icons.Outlined.VerifiedUser,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun BodyNoticeBannerPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Card)) {
            BodyNoticeBanner(
                NoticeTone.Warning,
                Icons.Outlined.Info,
                "Too large for the JSON tree — showing plain text. Search still works.",
            )
            Spacer(Modifier.height(12.dp))
            BodyNoticeBanner(
                NoticeTone.Neutral,
                Icons.Outlined.Info,
                "Search is not available for binary content. Register a renderer to decode protobuf.",
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun NetstatEmptyHintPreview() {
    NetstatTheme {
        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
            NetstatEmptyHint(
                icon = Icons.Default.Search,
                title = "No matches for “payment_intent”",
                body = "Search covers URLs, headers and the first 8 KB of each body. Try a shorter term or clear the active filters.",
                ctaLabel = "Clear filters",
                onCta = {},
            )
        }
    }
}
