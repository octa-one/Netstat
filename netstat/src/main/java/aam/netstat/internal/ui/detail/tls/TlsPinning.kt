package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.data.db.PinnedKeyCapture
import aam.netstat.internal.data.db.PinningCapture
import aam.netstat.internal.data.db.PinningSerializer
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One SPKI pin configured for the host, and whether the verified chain matched it.
 *
 * [matched] is null when the capture could not tell — a pin on a CA the server does not transmit
 * is missing from the presented chain and may still be the pin that secured the connection, so it
 * is rendered as unverified rather than as an unused backup pin.
 */
internal data class PinnedKey(
    val pin: String,
    val matched: Boolean?,
    /** Chain position that matched, e.g. "leaf" — only set when [matched] is true. */
    val matchedAt: String? = null,
)

/**
 * Certificate-pinning state for a connection (designs 2y/2z ENFORCED, 3a NOT CONFIGURED).
 * [presentedPin] is the leaf's SPKI pin, offered for copy when nothing is pinned yet.
 */
internal data class PinningInfo(
    val enforced: Boolean,
    val pins: List<PinnedKey> = emptyList(),
    val pinSetExpiry: String? = null,
    val presentedPin: String? = null,
)

/**
 * Pinning state of a captured response, or null when no card may be shown.
 *
 * Null is the answer for anything we did not positively observe: a response with no `pinning`
 * column (the capture path never looked at a pinner), and a capture that saw a `CertificatePinner`
 * but could not read the pins for this host. "NOT CONFIGURED" is a security claim — it is only
 * rendered for a capture that says there was no pinner at all.
 */
internal fun pinningInfo(response: HttpResponseEntity?): PinningInfo? {
    val capture = PinningSerializer.parse(response?.pinning) ?: return null
    return when {
        // 2y/2z: pins covering this host were read off the client's pinner.
        capture.enforced -> PinningInfo(
            enforced = true,
            pins = capture.pins.map { pin ->
                PinnedKey(
                    pin = pin.pin,
                    matched = pin.matched,
                    matchedAt = pin.matchedAt.takeIf { pin.matched == true },
                )
            },
            pinSetExpiry = capture.pinSetExpiry,
        )
        // 3a: captured, and there was definitely nothing pinned.
        !capture.pinnerConfigured && capture.pins.isEmpty() -> PinningInfo(
            enforced = false,
            presentedPin = capture.presentedPin,
        )
        else -> null
    }
}

private val EnforcedRole = RoleColors(NetstatColors.SecureDark, NetstatColors.SecureContainer)

/** The "Certificate pinning" card of 2y/2z (enforced) and 3a (not configured). */
@Composable
internal fun PinningCard(info: PinningInfo, modifier: Modifier = Modifier, onCopyPin: (String) -> Unit = {}) {
    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 15.dp, end = 15.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("Certificate pinning")
            Spacer(Modifier.weight(1f))
            Pill(
                text = if (info.enforced) "ENFORCED" else "NOT CONFIGURED",
                role = if (info.enforced) EnforcedRole else RolePalette.Neutral,
                fontSize = 10.sp,
                horizontal = 8.dp,
                vertical = 2.dp,
                radius = 8.dp,
            )
        }
        if (info.enforced) {
            info.pins.forEach { pin ->
                CardRowDivider()
                PinRow(
                    pin = pin.pin,
                    marker = { PinMarker(pin.matched) },
                    caption = pinCaption(pin),
                    captionColor = if (pin.matched == true) NetstatColors.SecureGreen else NetstatColors.TextFaint,
                )
            }
            info.pinSetExpiry?.let { expiry ->
                CardRowDivider()
                PinFootnote(expiry)
            }
        } else {
            CardRowDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = NetstatColors.Warning,
                    modifier = Modifier.padding(top = 1.dp).size(16.dp),
                )
                Text(
                    "No pins configured. Traffic to this host is trusted on the system store alone, " +
                        "so a device-installed CA can read it.",
                    style = NetstatType.Body.copy(fontSize = 12.sp, lineHeight = 18.sp),
                )
            }
            info.presentedPin?.let { pin ->
                CardRowDivider()
                PinRow(
                    pin = pin,
                    marker = { PresentedPinMarker() },
                    // Says what the value actually is, so it can be pasted into a pinner as-is.
                    // Deliberately client-agnostic wording — :netstat core names no HTTP library.
                    caption = "leaf public key · SPKI SHA-256, the value to pin",
                    emphasised = false,
                    trailing = {
                        Text(
                            "Copy pin",
                            style = NetstatType.Chip.copy(color = NetstatColors.Accent),
                            modifier = Modifier
                                .clip(NetstatShapes.Chip)
                                .clickable { onCopyPin(pin) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                        )
                    },
                )
            }
        }
    }
}

/**
 * One pin line. The configured pins of 2y/2z carry a status [marker] and a [caption]; 3a's
 * presented pin carries neither — nothing is pinned there, so it is offered for copy via
 * [trailing] rather than stated as a verdict, and reads de-emphasised ([emphasised] = false).
 * Long pins wrap rather than truncate: the whole value is the point.
 */
@Composable
private fun PinRow(
    pin: String,
    modifier: Modifier = Modifier,
    marker: (@Composable () -> Unit)? = null,
    caption: String? = null,
    captionColor: Color = NetstatColors.TextFaint,
    emphasised: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (marker != null) {
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { marker() }
        }
        Column(Modifier.weight(1f)) {
            Text(
                pin,
                style = NetstatType.Meta.copy(
                    fontSize = if (emphasised) 12.sp else 11.5.sp,
                    color = if (emphasised) NetstatColors.TextPrimary else NetstatColors.TextTertiary,
                ),
            )
            if (caption != null) {
                Spacer(Modifier.height(2.dp))
                Text(caption, style = NetstatType.Caption.copy(fontSize = 10.5.sp, color = captionColor))
            }
        }
        trailing?.invoke()
    }
}

/**
 * 3a's presented pin: a filled neutral dot, the same mark the certificate chain gives the leaf.
 * Deliberately neither the green check nor the hollow ring — this pin matched nothing and failed
 * nothing, it is simply what the server put on the wire.
 */
@Composable
private fun PresentedPinMarker() {
    Box(Modifier.size(9.dp).clip(CircleShape).background(NetstatColors.TextMuted))
}

/** 2y/2z's per-pin status dot: a green check for the pin that matched, a hollow ring otherwise. */
@Composable
private fun PinMarker(matched: Boolean?) {
    if (matched == true) {
        Icon(
            Icons.Default.Check,
            contentDescription = null,
            tint = NetstatColors.SecureGreen,
            modifier = Modifier.size(15.dp),
        )
    } else {
        Box(Modifier.size(9.dp).border(2.dp, NetstatColors.Outline, CircleShape))
    }
}

private fun pinCaption(pin: PinnedKey): String = when (pin.matched) {
    true -> "matched this connection · ${pin.matchedAt ?: "leaf"}"
    false -> "backup pin · not presented"
    // Never claim an unused backup pin for a match we could not verify.
    null -> "not in the presented chain · match unverified"
}

@Composable
private fun PinFootnote(expiry: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Spacer(Modifier.size(16.dp))
        Text(
            buildAnnotatedString {
                append("Pin set expires ")
                withStyle(SpanStyle(color = NetstatColors.TextPrimary)) { append(expiry) }
                append(" · a mismatch aborts the connection before any bytes are sent")
            },
            style = NetstatType.Body.copy(
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = NetstatColors.TextMuted,
            ),
        )
    }
}

// --- Previews ---

private val previewEnforcedPinning = PinningInfo(
    enforced = true,
    pins = listOf(
        PinnedKey("sha256/9f2c6e7b1a4d…", matched = true, matchedAt = "leaf"),
        PinnedKey("sha256/4b71e0c3d582…", matched = false),
        PinnedKey("sha256/1c05d3ff8e91…", matched = null),
    ),
    pinSetExpiry = "14 Nov 2026",
)

private val previewUnpinned = PinningInfo(
    enforced = false,
    presentedPin = "sha256/2d8f91ab77c4…",
)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun PinningCardEnforcedPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp)) { PinningCard(previewEnforcedPinning) }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun PinningCardUnpinnedPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp)) { PinningCard(previewUnpinned) }
    }
}

private val previewEnforcedCapture = PinningCapture(
    enforced = true,
    pinnerConfigured = true,
    pins = listOf(
        PinnedKeyCapture("sha256/9f2c6e7b1a4d…", matched = true, matchedAt = "leaf"),
        PinnedKeyCapture("sha256/4b71e0c3d582…", matched = false),
        PinnedKeyCapture("sha256/1c05d3ff8e91…", matched = null),
    ),
    presentedPin = "sha256/9f2c6e7b1a4d…",
    pinSetExpiry = "14 Nov 2026",
)

private val previewUnpinnedCapture = PinningCapture(
    pinnerConfigured = false,
    presentedPin = "sha256/2d8f91ab77c4…",
)

private fun previewResponse(capture: PinningCapture?) = HttpResponseEntity(
    transactionId = 1L,
    statusCode = 200,
    headers = "",
    bodyRef = null,
    bodyPreview = null,
    contentType = null,
    size = 0L,
    durationMs = 0L,
    tlsVersion = "TLSv1.3",
    cipherSuite = "TLS_AES_128_GCM_SHA256",
    pinning = capture?.let(PinningSerializer::serialize),
)

/** The whole seam: two persisted captures render, a never-captured response renders nothing. */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun PinningFromCapturePreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            pinningInfo(previewResponse(previewEnforcedCapture))?.let { PinningCard(it) }
            pinningInfo(previewResponse(previewUnpinnedCapture))?.let { PinningCard(it) }
            pinningInfo(previewResponse(null))?.let { PinningCard(it) }
        }
    }
}
