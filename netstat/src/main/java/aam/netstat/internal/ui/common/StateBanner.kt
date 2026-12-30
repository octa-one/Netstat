package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.MonoFamily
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
    /** The small button of a [BannerAction]: the banner's own tone, so that it belongs to it. */
    val actionBox: Color = iconBox,
    val actionText: Color = iconTint,
    /** A [BannerToggle] while it is on. */
    val switchTrack: Color = accent,
    val switchThumb: Color = container,
)

/** What a banner offers to do about the state it names: "Resume". */
@Immutable
internal class BannerAction(val label: String, val onClick: () -> Unit)

/** In place of a [BannerAction] where the state can be switched back on too; the whole banner flips it. */
@Immutable
internal class BannerToggle(val checked: Boolean, val onChange: (Boolean) -> Unit)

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
    )
    BannerTone.Warning -> BannerColors(
        container = NetstatColors.WarningBanner,
        accent = NetstatColors.Warning,
        iconBox = NetstatColors.WarningTile,
        iconTint = NetstatColors.WarningDark,
        title = NetstatColors.WarningDark,
        subtitle = NetstatColors.Warning,
        switchTrack = NetstatColors.WarningFill,
        switchThumb = NetstatColors.OnWarningFill,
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
        // Grey on grey would read as switched off.
        actionBox = NetstatColors.AccentContainer,
        actionText = NetstatColors.OnAccentContainer,
        switchTrack = NetstatColors.AccentFill,
        switchThumb = NetstatColors.OnAccentFill,
    )
    BannerTone.Error -> BannerColors(
        container = NetstatColors.ErrorRowBg,
        accent = NetstatColors.Error,
        iconBox = NetstatColors.ErrorTile,
        iconTint = NetstatColors.OnErrorContainer,
        title = NetstatColors.OnErrorContainer,
        subtitle = NetstatColors.Error,
    )
}

/**
 * The compact banner: a tinted 16dp card, a glowing status dot (or a 34dp icon tile when [icon] is
 * given), 13.5sp Medium title, 12sp Roboto subtitle: it is a sentence, and mono is for what was
 * captured.
 *
 * Says something *about* the screen: how to read it, what is switched on. How the thing on the
 * screen turned out is a [VerdictBanner]. The dot is a connection's state; anything else has an
 * [icon]. [action] is the one thing to do about it, a button at the end; [onClick] is where the
 * whole banner leads.
 */
@Composable
internal fun StateBanner(
    tone: BannerTone,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    action: BannerAction? = null,
    toggle: BannerToggle? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val c = tone.colors()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .netstatCardSurface(c.container)
            .then(
                when {
                    toggle != null -> Modifier.toggleable(toggle.checked, role = Role.Switch, onValueChange = toggle.onChange)
                    onClick != null -> Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick)
                    else -> Modifier
                },
            )
            .padding(CardActionPadding),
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
                Text(subtitle, style = NetstatType.BannerSubtitle.copy(color = c.subtitle))
            }
        }
        if (action != null) {
            Box(
                modifier = Modifier
                    .height(IconTileSize.Banner.box)
                    .clip(NetstatShapes.Chip)
                    .background(c.actionBox)
                    .clickable(role = Role.Button, onClick = debounced(action.onClick))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(action.label, style = NetstatType.Action.copy(fontSize = 13.sp, color = c.actionText))
            }
        }
        if (toggle != null) {
            Switch(
                checked = toggle.checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = c.switchTrack, checkedThumbColor = c.switchThumb),
            )
        }
    }
}

/** How the thing a screen is about turned out. The tones of a [VerdictBanner]. */
internal enum class Verdict { Good, Doubtful, Failed }

@Immutable
private class VerdictColors(
    val top: Color,
    val bottom: Color,
    val iconBox: Color,
    val iconTint: Color,
    val title: Color,
    val subtitle: Color,
)

@Composable
@ReadOnlyComposable
private fun Verdict.colors(): VerdictColors = when (this) {
    Verdict.Good -> VerdictColors(
        top = NetstatColors.SecureContainer,
        bottom = NetstatColors.SecureCell,
        iconBox = NetstatColors.SecureFill,
        iconTint = NetstatColors.OnSecureFill,
        title = NetstatColors.SecureDark,
        subtitle = NetstatColors.SecureMid,
    )
    Verdict.Doubtful -> VerdictColors(
        top = NetstatColors.WarningBannerTop,
        bottom = NetstatColors.WarningBanner,
        iconBox = NetstatColors.WarningFill,
        iconTint = NetstatColors.OnWarningFill,
        title = NetstatColors.WarningDark,
        subtitle = NetstatColors.WarningDark,
    )
    Verdict.Failed -> VerdictColors(
        top = NetstatColors.ErrorBannerTop,
        bottom = NetstatColors.ErrorBannerBottom,
        iconBox = NetstatColors.ErrorHeroTile,
        iconTint = NetstatColors.OnErrorFill,
        title = NetstatColors.ErrorTitle,
        subtitle = NetstatColors.OnErrorContainer,
    )
}

/**
 * The large banner, one per screen at most: "Request failed", "Connection is secure". The gradient
 * and the solid 44dp tile are its own, so that an outcome is never taken for a notice ([StateBanner]).
 *
 * [detail] is what was captured about it, in mono; [copyText] adds a button that copies it, in full
 * where [detail] is shortened. [content] is for a verdict that carries more than text.
 */
@Composable
internal fun VerdictBanner(
    verdict: Verdict,
    title: String,
    subtitle: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    detail: String? = null,
    copyText: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val c = verdict.colors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .netstatCardSurface(Brush.verticalGradient(listOf(c.top, c.bottom)))
            .padding(CardInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint = c.iconTint, background = c.iconBox, size = IconTileSize.Hero)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = NetstatType.BannerTitle.copy(color = c.title))
                if (subtitle != null) Text(subtitle, style = NetstatType.BannerSubtitle.copy(color = c.subtitle))
            }
            if (!copyText.isNullOrEmpty()) {
                val copy = rememberCopyAction()
                CopyIconButton(
                    contentDescription = "Copy error",
                    onClick = { copy(copyText) },
                    modifier = Modifier.offset(x = CopyIconInset),
                    tint = c.subtitle,
                )
            }
        }
        if (!detail.isNullOrEmpty()) {
            Text(
                detail,
                fontFamily = MonoFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.subtitle,
                lineHeight = 19.5.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NetstatColors.InsetVeil)
                    .padding(horizontal = 13.dp, vertical = 11.dp),
            )
        }
        content?.invoke()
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
                    .clickable(role = Role.Button, onClick = debounced(onCta))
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

@Composable
private fun Verdicts(dark: Boolean) {
    NetstatTheme(darkTheme = dark) {
        Column(
            Modifier.background(NetstatColors.Screen).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VerdictBanner(
                Verdict.Failed,
                "Request failed",
                "The connection timed out",
                Icons.Default.Warning,
                detail = "Connection timed out after 30000ms",
                copyText = "Connection timed out after 30000ms",
            )
            VerdictBanner(Verdict.Doubtful, "Expires soon", "Renew before requests start failing", Icons.Default.Warning)
            VerdictBanner(Verdict.Good, "Chain verified", "R3, anchored at ISRG Root X1", Icons.Outlined.VerifiedUser)
        }
    }
}

@Preview(widthDp = 360)
@Composable
private fun VerdictBannerPreview() = Verdicts(dark = false)

@Preview(widthDp = 360)
@Composable
private fun VerdictBannerDarkPreview() = Verdicts(dark = true)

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
