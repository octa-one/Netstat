package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.data.db.HttpResponseEntity
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.formatTlsVersion
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.absoluteValue

/** Distinguished-name helpers + certificate date parsing for the TLS screens. */

internal fun extractCN(dn: String): String =
    dnComponent(dn, "CN") ?: dn

internal fun extractOrg(dn: String): String? = dnComponent(dn, "O")

/** A compact issuer label, e.g. "R3 · Let's Encrypt". */
internal fun issuerLabel(dn: String): String {
    val cn = dnComponent(dn, "CN")
    val org = dnComponent(dn, "O")
    return when {
        cn != null && org != null && cn != org -> "$cn · $org"
        cn != null -> cn
        org != null -> org
        else -> dn
    }
}

private fun dnComponent(dn: String, key: String): String? =
    dn.split(",").map { it.trim() }.firstOrNull { it.startsWith("$key=") }?.removePrefix("$key=")

/**
 * Protocol label for the TLS screens. JSSE names TLS 1.0 "TLSv1" and SSL 3.0 "SSLv3", which the
 * shared [formatTlsVersion] renders as "TLS 1" / "SSL 3"; the design writes the minor version out
 * ("TLS 1.0"), so a bare major gets a ".0" here.
 */
internal fun tlsVersionLabel(version: String?): String {
    val label = formatTlsVersion(version)
    val digits = label.substringAfterLast(' ')
    return if (digits.isNotEmpty() && digits.all { it.isDigit() }) "$label.0" else label
}

/** Shorten a cipher suite for a compact cell, e.g. TLS_AES_128_GCM_SHA256 -> AES_128_GCM. */
internal fun shortenCipher(cipher: String): String =
    cipher.removePrefix("TLS_").removePrefix("SSL_").substringBefore("_SHA")

/** The bulk-cipher part of a suite name, e.g. TLS_RSA_WITH_AES_128_CBC_SHA -> AES_128_CBC_SHA. */
internal fun cipherBody(cipher: String): String {
    val name = cipher.removePrefix("TLS_").removePrefix("SSL_")
    val idx = name.indexOf("_WITH_")
    return if (idx > 0) name.substring(idx + "_WITH_".length) else name
}

/** Compact signature-algorithm label, e.g. "SHA256withRSA" -> "SHA256/RSA". */
internal fun shortenSignature(algorithm: String?): String {
    if (algorithm.isNullOrBlank()) return "—"
    val idx = algorithm.indexOf("with", ignoreCase = true)
    return if (idx > 0) algorithm.substring(0, idx) + "/" + algorithm.substring(idx + 4) else algorithm
}

/** Serial numbers render colon-grouped: "049F2C7B" -> "04:9F:2C:7B". */
internal fun formatSerial(serial: String): String {
    val hex = serial.filter { !it.isWhitespace() && it != ':' }
    if (hex.isEmpty()) return "—"
    val padded = if (hex.length % 2 == 0) hex else "0$hex"
    return padded.chunked(2).joinToString(":")
}

/** Position of a certificate in the chain: "leaf · end-entity" / "intermediate" / "root · trusted". */
internal fun chainRole(index: Int, lastIndex: Int): String = when {
    index == 0 -> "leaf · end-entity"
    index == lastIndex -> "root · trusted"
    else -> "intermediate"
}

private val CERT_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault())
private val CERT_DATE_YEAR_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d yyyy").withZone(ZoneId.systemDefault())

internal fun parseCertInstant(value: String): Instant? =
    runCatching { Instant.parse(value) }.getOrNull()

/** "May 16" (falls back to the raw string if unparseable). */
internal fun formatCertShort(value: String): String =
    parseCertInstant(value)?.let { CERT_DATE_FORMAT.format(it) } ?: value

/** "Sep 11 2026" — the validity end date always carries its year. */
internal fun formatCertLong(value: String): String =
    parseCertInstant(value)?.let { CERT_DATE_YEAR_FORMAT.format(it) } ?: value

/**
 * The validity range as the design writes it (1v/2y/2z): the start date only carries a year
 * when it differs from the end date's, the end date always does.
 */
internal fun formatValidityRange(validFrom: String, validTo: String): Pair<String, String> {
    val from = parseCertInstant(validFrom)
    val to = parseCertInstant(validTo)
    val zone = ZoneId.systemDefault()
    val sameYear = from != null && to != null &&
        from.atZone(zone).year == to.atZone(zone).year
    return (if (sameYear) formatCertShort(validFrom) else formatCertLong(validFrom)) to formatCertLong(validTo)
}

/**
 * Validity progress [0f,1f] and days remaining, or null if dates can't be parsed.
 */
internal data class Validity(val progress: Float, val daysRemaining: Long, val expired: Boolean)

internal fun computeValidity(validFrom: String, validTo: String): Validity? {
    val from = parseCertInstant(validFrom) ?: return null
    val to = parseCertInstant(validTo) ?: return null
    val now = Instant.now()
    val total = (to.toEpochMilli() - from.toEpochMilli()).coerceAtLeast(1)
    val elapsed = (now.toEpochMilli() - from.toEpochMilli()).coerceIn(0, total)
    val days = ChronoUnit.DAYS.between(now, to)
    return Validity(
        progress = elapsed.toFloat() / total.toFloat(),
        daysRemaining = days,
        expired = now.isAfter(to),
    )
}

/** Certificates expiring within this window get the amber treatment (design 2y). */
internal const val EXPIRING_SOON_DAYS = 30L

/** Overall security verdict for a connection — drives the banner and which cards are shown. */
internal enum class TlsStatus { Secure, Expiring, Weak, Expired }

internal fun tlsStatus(
    validity: Validity?,
    leafExpired: Boolean,
    tlsVersion: String?,
    cipherSuite: String?,
): TlsStatus {
    val expired = leafExpired || validity?.expired == true
    return when {
        expired -> TlsStatus.Expired
        TlsAnalyzer.isWeakConfiguration(tlsVersion, cipherSuite) -> TlsStatus.Weak
        validity != null && validity.daysRemaining <= EXPIRING_SOON_DAYS -> TlsStatus.Expiring
        else -> TlsStatus.Secure
    }
}

/**
 * The same verdict computed straight off a captured response — chain parsing included. The
 * transaction detail's Security card (1d) uses this so its badge can never claim "Valid" for a
 * connection the TLS screen (2y/2z/3a) calls expiring, weak or expired.
 */
internal fun tlsStatusFor(response: HttpResponseEntity?): TlsStatus {
    val leaf = parseCertificateChain(response?.certificateChain).firstOrNull()
    val validity = leaf?.let { computeValidity(it.validFrom, it.validTo) }
    return tlsStatus(validity, leaf?.isExpired == true, response?.tlsVersion, response?.cipherSuite)
}

/** The bar/label tone for a certificate's remaining life: neutral, amber or red. */
internal fun validityTone(validity: Validity?, expired: Boolean): Color = when {
    expired || validity?.expired == true -> NetstatColors.Error
    validity != null && validity.daysRemaining <= EXPIRING_SOON_DAYS -> NetstatColors.WarningBar
    else -> NetstatColors.TextMuted
}

/**
 * Text tone that goes with [validityTone]: the design tints the end date and the remaining-days
 * figure amber [NetstatColors.Warning] / red, one step darker than the bar's [NetstatColors.WarningBar].
 */
internal fun validityTextTone(validity: Validity?, expired: Boolean): Color = when {
    expired || validity?.expired == true -> NetstatColors.Error
    validity != null && validity.daysRemaining <= EXPIRING_SOON_DAYS -> NetstatColors.Warning
    else -> NetstatColors.TextMuted
}

/** "5 days" while valid, "Expired 3 days ago" once past the end date (2y/2z). */
internal fun expiryLabel(validity: Validity?, expired: Boolean): String {
    val days = validity?.daysRemaining
    return when {
        days == null -> if (expired) "Expired" else "—"
        expired || days < 0 -> when (val past = days.absoluteValue) {
            0L -> "Expired today"
            1L -> "Expired 1 day ago"
            else -> "Expired $past days ago"
        }
        days == 0L -> "today"
        days == 1L -> "1 day"
        else -> "$days days"
    }
}

/** "34 days left" — the validity card's trailing figure (1v). */
internal fun daysLeftLabel(validity: Validity?, expired: Boolean): String = when {
    validity == null -> if (expired) "Expired" else "—"
    expired || validity.expired || validity.daysRemaining < 0 -> expiryLabel(validity, true)
    validity.daysRemaining == 1L -> "1 day left"
    else -> "${validity.daysRemaining} days left"
}

/** Colors of the certificate-chain timeline: filled leaf marker, hollow rings, connector line. */
internal object ChainDot {
    val Leaf = NetstatColors.TextSecondary
    val Ring = Color(0xFFA9ACB6)
    val Line = Color(0xFFD3D2DA)
}

/**
 * One tappable row of the certificate chain (1j): a filled marker for the leaf, a hollow ring for
 * intermediates and the root, a connector line spanning the whole row, subject over role, chevron.
 */
@Composable
internal fun CertChainRow(
    subject: String,
    role: String,
    isLeaf: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick).height(IntrinsicSize.Min),
    ) {
        Column(
            modifier = Modifier.width(10.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(4.dp))
            if (isLeaf) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(ChainDot.Leaf))
            } else {
                Box(Modifier.size(10.dp).border(2.dp, ChainDot.Ring, CircleShape))
            }
            if (!isLast) {
                Spacer(Modifier.weight(1f).padding(top = 3.dp).width(2.dp).background(ChainDot.Line))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 14.dp)) {
            Text(subject, style = NetstatType.CardTitle.copy(fontSize = 13.sp))
            Spacer(Modifier.height(1.dp))
            Text(role, style = NetstatType.Meta.copy(fontSize = 11.sp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NetstatColors.TextFaint,
            modifier = Modifier.padding(top = 5.dp).size(18.dp),
        )
    }
}

/**
 * A connection-detail row of design 3a: a fixed 104dp caption, the mono value, and — when the
 * value is what makes the configuration weak — an amber tint plus a warning triangle.
 */
@Composable
internal fun TlsValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    weak: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = NetstatType.Caption.copy(color = NetstatColors.TextMuted),
            modifier = Modifier.width(104.dp),
        )
        Text(
            value,
            style = NetstatType.Value.copy(
                color = if (weak) NetstatColors.Warning else NetstatColors.TextPrimary,
            ),
            modifier = Modifier.weight(1f),
        )
        if (weak) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = NetstatColors.Warning,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * The segmented validity bar of designs 1v/2y/2z: a 6dp track split into an elapsed segment
 * (neutral [NetstatColors.DividerStrong]) and a remaining segment in [tone], with a 4dp gap.
 * [progress] is the *elapsed* fraction — at 1f the whole bar is neutral (expired).
 */
@Composable
internal fun ValidityBar(progress: Float, tone: Color, modifier: Modifier = Modifier) {
    val elapsed = progress.coerceIn(0f, 1f)
    val remaining = 1f - elapsed
    Row(
        modifier = modifier.fillMaxWidth().height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (elapsed > 0f) {
            Box(
                Modifier.weight(elapsed).fillMaxHeight().clip(RoundedCornerShape(3.dp))
                    .background(NetstatColors.DividerStrong),
            )
        }
        if (remaining > 0f) {
            Box(Modifier.weight(remaining).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(tone))
        }
    }
}

/** Fingerprint block: label + copy affordance over the wrapped mono digest (1L/1v). */
@Composable
internal fun FingerprintRow(label: String, value: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = NetstatColors.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            CopyIconButton(
                contentDescription = "Copy $label",
                onClick = onCopy,
                icon = Icons.Outlined.ContentCopy,
                iconSize = 16.dp,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(value, style = NetstatType.Value.copy(fontSize = 11.5.sp, lineHeight = 18.sp))
    }
}

/**
 * Caption label over a mono value — the certificate card's "Issued to" / "Issued by" rows.
 * [valueColor] carries the status tone of the "Expires in" / "Status" rows (2y/2z).
 */
@Composable
internal fun LabeledMonoValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = NetstatColors.TextPrimary,
) {
    Column(modifier) {
        Text(label, style = NetstatType.Caption.copy(color = NetstatColors.TextMuted))
        Spacer(Modifier.height(2.dp))
        Text(value, style = NetstatType.Value.copy(color = valueColor))
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ValidityBarPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ValidityBar(progress = 0.62f, tone = NetstatColors.TextMuted)
            ValidityBar(progress = 0.92f, tone = NetstatColors.WarningBar)
            ValidityBar(progress = 1f, tone = NetstatColors.Error)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun FingerprintRowPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LabeledMonoValue("Issued to", "CN = api.example.com")
            LabeledMonoValue("Expires in", "5 days", valueColor = NetstatColors.Warning)
            FingerprintRow(
                "SHA-256",
                "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11",
                onCopy = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun CertChainRowPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Card).padding(15.dp)) {
            CertChainRow("*.example.com", chainRole(0, 2), isLeaf = true, isLast = false, onClick = {})
            CertChainRow("R3", chainRole(1, 2), isLeaf = false, isLast = false, onClick = {})
            CertChainRow("ISRG Root X1", chainRole(2, 2), isLeaf = false, isLast = true, onClick = {})
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TlsValueRowPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp).background(NetstatColors.Card)) {
            TlsValueRow("Protocol", "TLS 1.0", weak = true)
            TlsValueRow("Cipher", "AES_128_CBC_SHA", weak = true)
            TlsValueRow("ALPN", "http/1.1")
        }
    }
}
