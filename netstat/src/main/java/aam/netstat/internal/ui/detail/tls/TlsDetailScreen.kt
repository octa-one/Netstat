package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.formatAlpn
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

// TlsStatus / tlsStatus() live in TlsComponents.kt — the transaction detail's Security card
// shares the verdict so the two screens can never disagree.

@Composable
internal fun TlsDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onCertificateClick: (Int) -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val sections by viewModel.sections.collectAsState()
    val response = detail?.response
    val host = detail?.request?.host

    val tlsVersion = response?.tlsVersion
    val cipherSuite = response?.cipherSuite
    // Decoding an X.509 chain is not composition work — the ViewModel does it once, off the
    // main thread, and both this screen and the per-certificate one read the result.
    val certs = sections.certificates
    val leaf = certs.firstOrNull()
    val validity = remember(leaf) { leaf?.let { computeValidity(it.validFrom, it.validTo) } }
    val status = tlsStatus(validity, leaf?.isExpired == true, tlsVersion, cipherSuite)
    val pinning = remember(response?.pinning) { pinningInfo(response) }

    val copy = rememberCopyAction()

    NetstatDetailScaffold(
        title = "Security",
        subtitle = host,
        onBack = onBack,
        loading = detail == null,
    ) { innerPadding ->
        when {
            tlsVersion == null && cipherSuite == null && certs.isEmpty() -> Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("No TLS information available", color = NetstatColors.TextTertiary)
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (status) {
                    TlsStatus.Secure -> SecureHeroCard(tlsVersion, response?.httpProtocol, cipherSuite, leaf)
                    TlsStatus.Weak -> StateBanner(
                        tone = BannerTone.Warning,
                        title = "Weak configuration",
                        subtitle = TlsAnalyzer.weaknessSummary(tlsVersion, cipherSuite),
                        icon = Icons.Outlined.WarningAmber,
                    )
                    TlsStatus.Expiring -> StateBanner(
                        tone = BannerTone.Warning,
                        title = "Expires soon",
                        subtitle = "Renew before requests start failing",
                        icon = Icons.Outlined.GppMaybe,
                    )
                    TlsStatus.Expired -> StateBanner(
                        tone = BannerTone.Error,
                        title = "Certificate expired",
                        subtitle = "Connections to this host are no longer trusted",
                        icon = Icons.Outlined.GppMaybe,
                    )
                }
                if (status == TlsStatus.Weak) {
                    TlsValuesCard(tlsVersion, response?.httpProtocol, cipherSuite)
                }
                if (leaf != null && (status == TlsStatus.Expiring || status == TlsStatus.Expired)) {
                    CertificateStatusCard(leaf, validity, expired = status == TlsStatus.Expired)
                }
                pinning?.let { info ->
                    PinningCard(info) { pin -> copy(pin, "Pin copied") }
                }
                if (certs.isNotEmpty()) ChainCard(certs, onCertificateClick)
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** The green hero of 1j: gradient card, 44dp shield tile and the 2x2 handshake grid. */
@Composable
private fun SecureHeroCard(
    tlsVersion: String?,
    alpn: String?,
    cipher: String?,
    leaf: CertificateInfo?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NetstatShapes.Card)
            .background(Brush.linearGradient(listOf(NetstatColors.SecureContainer, NetstatColors.SecureCell)))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(NetstatColors.SecureGreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Connection is secure", style = NetstatType.BannerTitle.copy(color = NetstatColors.SecureDark))
                Text(
                    "Verified certificate · no issues found",
                    style = NetstatType.BannerSubtitle.copy(color = NetstatColors.SecureMid),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(NetstatColors.SecureGreen.copy(alpha = 0.16f)),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                GreenCell("Protocol", tlsVersionLabel(tlsVersion), Modifier.weight(1f).fillMaxHeight())
                GreenCell("ALPN", formatAlpn(alpn), Modifier.weight(1f).fillMaxHeight())
            }
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                // The design's 4th cell is "Key exchange"; OkHttp's Handshake doesn't expose the
                // negotiated group, so we show the certificate's signature algorithm instead.
                GreenCell("Cipher", cipher?.let(::shortenCipher) ?: "—", Modifier.weight(1f).fillMaxHeight(), valueFontSize = 12.sp)
                GreenCell("Signature", shortenSignature(leaf?.signatureAlgorithm), Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun GreenCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueFontSize: TextUnit = 13.sp,
) {
    Column(
        modifier = modifier.background(NetstatColors.SecureCell).padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Text(label.uppercase(), style = NetstatType.SectionLabel.copy(fontSize = 10.sp, color = NetstatColors.SecureMid))
        Spacer(Modifier.height(3.dp))
        Text(value, style = NetstatType.StatValueSmall.copy(fontSize = valueFontSize, color = NetstatColors.SecureDark), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Design 3a: the handshake values as rows, with the weak ones tinted amber and flagged. */
@Composable
private fun TlsValuesCard(
    tlsVersion: String?,
    alpn: String?,
    cipher: String?,
    modifier: Modifier = Modifier,
) {
    val keyExchange = TlsAnalyzer.keyExchange(cipher)
    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        TlsValueRow("Protocol", tlsVersionLabel(tlsVersion), weak = TlsAnalyzer.isWeakProtocol(tlsVersion))
        CardRowDivider()
        TlsValueRow(
            "Cipher",
            cipher?.let(::cipherBody) ?: "—",
            weak = TlsAnalyzer.isWeakCipher(cipher),
        )
        CardRowDivider()
        TlsValueRow("ALPN", formatAlpn(alpn))
        if (keyExchange != null) {
            CardRowDivider()
            TlsValueRow("Key exchange", keyExchange, weak = TlsAnalyzer.isWeakKeyExchange(keyExchange))
        }
    }
}

/** Designs 2y/2z: who the certificate is for, and how much life it has left. */
@Composable
private fun CertificateStatusCard(
    leaf: CertificateInfo,
    validity: Validity?,
    expired: Boolean,
    modifier: Modifier = Modifier,
) {
    val (fromLabel, toLabel) = remember(leaf) { formatValidityRange(leaf.validFrom, leaf.validTo) }
    val tone = validityTone(validity, expired)
    val textTone = validityTextTone(validity, expired)
    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Certificate")
        Spacer(Modifier.height(13.dp))
        LabeledMonoValue("Issued to", "CN = ${extractCN(leaf.subject)}")
        Spacer(Modifier.height(11.dp))
        LabeledMonoValue("Issued by", issuerLabel(leaf.issuer))
        Spacer(Modifier.height(11.dp))
        LabeledMonoValue(
            label = if (expired) "Status" else "Expires in",
            value = expiryLabel(validity, expired),
            valueColor = textTone,
        )
        Spacer(Modifier.height(13.dp))
        // The bar shows what is *left*: elapsed life is the neutral track, remaining is toned.
        ValidityBar(progress = if (expired) 1f else (validity?.progress ?: 0.5f), tone = tone)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(fromLabel, style = NetstatType.Meta.copy(fontSize = 11.sp))
            Text(toLabel, style = NetstatType.Meta.copy(fontSize = 11.sp, color = textTone))
        }
    }
}

/** Design 1j: the chain as a timeline, every node opening its certificate (1v). */
@Composable
private fun ChainCard(
    certs: List<CertificateInfo>,
    onCertificateClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    NetstatCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Certificate chain")
        Spacer(Modifier.height(11.dp))
        certs.forEachIndexed { index, cert ->
            CertChainRow(
                subject = extractCN(cert.subject),
                role = chainRole(index, certs.lastIndex),
                isLeaf = index == 0,
                isLast = index == certs.lastIndex,
                onClick = { onCertificateClick(index) },
            )
        }
    }
}

// --- Previews ---

internal val previewLeafCert = CertificateInfo(
    subject = "CN=*.example.com, O=Example Ltd",
    issuer = "CN=R3, O=Let's Encrypt",
    validFrom = "2026-05-16T00:00:00Z",
    validTo = "2026-09-11T23:59:59Z",
    serialNumber = "049F2C7B1EA366D0",
    signatureAlgorithm = "SHA256withECDSA",
    sha256Fingerprint = "96:BC:EC:06:26:49:76:F3:74:60:77:9A:CF:28:C5:A7:CF:E8:A3:C0:AA:E1:1A:8F:FC:EE:05:C0:BD:DF:08:C6",
    sha1Fingerprint = "CA:BD:2A:79:A1:07:6A:31:F2:1D:25:36:35:CB:03:9D:43:29:A5:E8",
    subjectAltNames = listOf("example.com", "*.example.com", "api.example.com", "cdn.example.com"),
    publicKeyAlgorithm = "ECDSA P-256",
)

internal val previewChain = listOf(
    previewLeafCert,
    CertificateInfo(
        subject = "CN=R3, O=Let's Encrypt",
        issuer = "CN=ISRG Root X1, O=Internet Security Research Group",
        validFrom = "2024-09-04T00:00:00Z",
        validTo = "2027-09-15T16:00:00Z",
        serialNumber = "912B084ACF0C18A753F6D62E25A75F5A",
        signatureAlgorithm = "SHA256withRSA",
        sha256Fingerprint = "73:0C:1B:DC:D8:5F:57:CE:5D:C0:BB:A7:33:E5:F1:BA:5A:92:5B:2A:77:1D:64:0A:26:F7:A4:54:22:4D:AD:3B",
        sha1Fingerprint = "A0:53:37:5B:FE:84:E8:B7:48:78:2C:7C:EE:15:82:7A:6A:F5:A4:05",
        publicKeyAlgorithm = "RSA 2048",
    ),
    CertificateInfo(
        subject = "CN=ISRG Root X1, O=Internet Security Research Group",
        issuer = "CN=ISRG Root X1, O=Internet Security Research Group",
        validFrom = "2015-06-04T11:04:38Z",
        validTo = "2035-06-04T11:04:38Z",
        serialNumber = "8210CFB0D240E3594463E0BB63828B00",
        signatureAlgorithm = "SHA256withRSA",
        sha256Fingerprint = "96:BC:EC:06:26:49:76:F3:74:60:77:9A:CF:28:C5:A7:CF:E8:A3:C0:AA:E1:1A:8F:FC:EE:05:C0:BD:DF:08:C6",
        sha1Fingerprint = "CA:BD:2A:79:A1:07:6A:31:F2:1D:25:36:35:CB:03:9D:43:29:A5:E8",
        publicKeyAlgorithm = "RSA 4096",
    ),
)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SecureHeroCardPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp)) {
            SecureHeroCard(
                tlsVersion = "TLSv1.3",
                alpn = "h2",
                cipher = "TLS_AES_128_GCM_SHA256",
                leaf = previewLeafCert,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun WeakConfigurationPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StateBanner(
                tone = BannerTone.Warning,
                title = "Weak configuration",
                subtitle = TlsAnalyzer.weaknessSummary("TLSv1", "TLS_RSA_WITH_AES_128_CBC_SHA"),
                icon = Icons.Outlined.WarningAmber,
            )
            TlsValuesCard("TLSv1", "http/1.1", "TLS_RSA_WITH_AES_128_CBC_SHA")
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ExpiringCertificatePreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StateBanner(
                tone = BannerTone.Warning,
                title = "Expires soon",
                subtitle = "Renew before requests start failing",
                icon = Icons.Outlined.GppMaybe,
            )
            CertificateStatusCard(
                leaf = previewLeafCert.copy(
                    subject = "CN=staging.example.com",
                    validFrom = "2026-06-20T00:00:00Z",
                    validTo = "2026-08-13T00:00:00Z",
                ),
                validity = Validity(progress = 0.92f, daysRemaining = 5L, expired = false),
                expired = false,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ExpiredCertificatePreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StateBanner(
                tone = BannerTone.Error,
                title = "Certificate expired",
                subtitle = "Connections to this host are no longer trusted",
                icon = Icons.Outlined.GppMaybe,
            )
            CertificateStatusCard(
                leaf = previewLeafCert.copy(
                    subject = "CN=legacy.example.com",
                    validFrom = "2025-05-16T00:00:00Z",
                    validTo = "2026-08-05T00:00:00Z",
                    isExpired = true,
                ),
                validity = Validity(progress = 1f, daysRemaining = -3L, expired = true),
                expired = true,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ChainCardPreview() {
    NetstatTheme {
        Column(Modifier.padding(14.dp)) { ChainCard(previewChain, onCertificateClick = {}) }
    }
}
