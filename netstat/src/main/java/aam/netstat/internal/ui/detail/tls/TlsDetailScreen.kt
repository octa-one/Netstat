package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.formatAlpn
import aam.netstat.internal.ui.common.formatTlsVersion
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

private val SecureDark = Color(0xFF06351C)
private val SecureMid = Color(0xFF2C6A45)
private val SecureCell = Color(0xFFE9F6EE)
private val LeafDot = Color(0xFF0F7B3D)
private val IntermediateDot = Color(0xFF7C9CD1)
private val RootDot = Color(0xFFA9ACB6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TlsDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val response = detail?.response
    val host = detail?.request?.host

    val tlsVersion = response?.tlsVersion
    val cipherSuite = response?.cipherSuite
    val certs = remember(response?.certificateChain) { parseCertificateChain(response?.certificateChain) }
    val secure = !TlsAnalyzer.isWeakCipher(cipherSuite) && !TlsAnalyzer.isWeakProtocol(tlsVersion)
    val warnings = listOfNotNull(
        TlsAnalyzer.getProtocolWarning(tlsVersion),
        TlsAnalyzer.getCipherWarning(cipherSuite),
    )

    Scaffold(
        containerColor = NetstatColors.Screen,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Security", style = NetstatType.ScreenTitle.copy(fontSize = 16.sp))
                        if (!host.isNullOrBlank()) {
                            Text(host, style = NetstatType.ScreenSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = NetstatColors.TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NetstatColors.Screen),
            )
        },
    ) { innerPadding ->
        when {
            detail == null -> Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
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
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SecureBanner(secure, tlsVersion, response?.httpProtocol, cipherSuite, certs.firstOrNull(), warnings)
                certs.firstOrNull()?.let { CertificateBlock(it) }
                certs.firstOrNull()?.subjectAltNames?.takeIf { it.isNotEmpty() }?.let { SanCard(it) }
                certs.firstOrNull()?.let { FingerprintsCard(it) }
                if (certs.isNotEmpty()) ChainCard(certs)
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun SecureBanner(
    secure: Boolean,
    tlsVersion: String?,
    alpn: String?,
    cipher: String?,
    leaf: CertificateInfo?,
    warnings: List<String>,
) {
    val brush = if (secure) Brush.linearGradient(listOf(NetstatColors.SecureContainer, SecureCell))
    else Brush.verticalGradient(listOf(NetstatColors.ErrorBannerTop, NetstatColors.ErrorBannerBottom))
    val iconBg = if (secure) LeafDot else NetstatColors.Error
    val title = if (secure) "Connection is secure" else "Connection may be insecure"
    val subtitle = if (secure) "Verified certificate · no issues found" else "Weak TLS configuration detected"

    Column(
        modifier = Modifier.fillMaxWidth().clip(NetstatShapes.Card).background(brush).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (secure) Icons.Outlined.VerifiedUser else Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = NetstatType.BannerTitle.copy(color = if (secure) SecureDark else NetstatColors.ErrorTitle))
                Text(subtitle, style = NetstatType.BannerSubtitle.copy(color = if (secure) SecureMid else NetstatColors.OnErrorContainer))
            }
        }
        if (secure) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(LeafDot.copy(alpha = 0.16f)),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    GreenCell("Protocol", formatTlsVersion(tlsVersion), Modifier.weight(1f).fillMaxHeight())
                    GreenCell("ALPN", formatAlpn(alpn), Modifier.weight(1f).fillMaxHeight())
                }
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    GreenCell("Cipher", cipher?.let(::shortenCipher) ?: "—", Modifier.weight(1f).fillMaxHeight(), valueFontSize = 12.sp)
                    GreenCell("Signature", shortenSignature(leaf?.signatureAlgorithm), Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            warnings.forEach { w ->
                Text(w, fontSize = 12.5.sp, color = NetstatColors.OnErrorContainer, lineHeight = 18.sp)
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
        modifier = modifier.background(SecureCell).padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Text(label.uppercase(), style = NetstatType.SectionLabel.copy(fontSize = 10.sp, color = SecureMid))
        Spacer(Modifier.height(3.dp))
        Text(value, style = NetstatType.StatValueSmall.copy(fontSize = valueFontSize, color = SecureDark), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CertificateBlock(leaf: CertificateInfo) {
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Certificate")
        Spacer(Modifier.height(13.dp))
        Field("Issued to", "CN = ${extractCN(leaf.subject)}")
        Spacer(Modifier.height(11.dp))
        Field("Issued by", issuerLabel(leaf.issuer))
        val validity = remember(leaf) { computeValidity(leaf.validFrom, leaf.validTo) }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatCertShort(leaf.validFrom), style = NetstatType.Meta.copy(fontSize = 11.sp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(NetstatColors.DividerStrong),
            ) {
                val frac = validity?.progress ?: if (leaf.isExpired) 1f else 0.5f
                Box(
                    Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape)
                        .background(if (leaf.isExpired) NetstatColors.Error else Color(0xFF5AB87A)),
                )
            }
            Text(formatCertShort(leaf.validTo), style = NetstatType.Meta.copy(fontSize = 11.sp))
        }
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val expired = leaf.isExpired || (validity?.expired == true)
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (expired) NetstatColors.Error else Color(0xFF5AB87A)))
            Spacer(Modifier.width(7.dp))
            Text(
                when {
                    expired -> "Certificate expired"
                    validity != null -> "${validity.daysRemaining} days remaining"
                    else -> "Valid"
                },
                style = NetstatType.Chip.copy(color = if (expired) NetstatColors.Error else LeafDot),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SanCard(sans: List<String>) {
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Subject alternative names")
        Spacer(Modifier.height(11.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sans.forEach { san ->
                Text(
                    san,
                    style = NetstatType.Value.copy(fontSize = 12.sp),
                    modifier = Modifier.clip(NetstatShapes.Chip).background(Color(0xFFE7E6EE)).padding(horizontal = 11.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun FingerprintsCard(leaf: CertificateInfo) {
    val clipboard = LocalClipboardManager.current
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Fingerprints")
        Spacer(Modifier.height(12.dp))
        FingerprintRow("SHA-256", leaf.sha256Fingerprint) { clipboard.setText(AnnotatedString(leaf.sha256Fingerprint)) }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.DividerStrong))
        Spacer(Modifier.height(12.dp))
        FingerprintRow("SHA-1", leaf.sha1Fingerprint) { clipboard.setText(AnnotatedString(leaf.sha1Fingerprint)) }
    }
}

@Composable
private fun FingerprintRow(label: String, value: String, onCopy: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = NetstatColors.TextSecondary, modifier = Modifier.weight(1f))
        Icon(
            Icons.Outlined.ContentCopy,
            contentDescription = "Copy $label",
            tint = NetstatColors.TextMuted,
            modifier = Modifier.size(16.dp).clickable(onClick = onCopy),
        )
    }
    Spacer(Modifier.height(4.dp))
    Text(value, style = NetstatType.Value.copy(fontSize = 11.5.sp, lineHeight = 18.sp))
}

@Composable
private fun ChainCard(certs: List<CertificateInfo>) {
    NetstatCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(15.dp)) {
        SectionLabel("Certificate chain")
        Spacer(Modifier.height(9.dp))
        certs.forEachIndexed { index, cert ->
            val isLast = index == certs.lastIndex
            val dotColor = when {
                index == 0 -> LeafDot
                isLast -> RootDot
                else -> IntermediateDot
            }
            val role = when {
                index == 0 -> "leaf · end-entity"
                isLast -> "root · trusted"
                else -> "intermediate"
            }
            if (index != 0) Spacer(Modifier.height(2.dp))
            Row {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(11.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                    if (!isLast) Box(Modifier.width(2.dp).height(20.dp).background(NetstatColors.Outline))
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.padding(bottom = if (isLast) 0.dp else 6.dp)) {
                    Text(extractCN(cert.subject), style = NetstatType.CardTitle.copy(fontSize = 13.sp))
                    Text(role, style = NetstatType.Meta.copy(fontSize = 11.sp))
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Text(label, style = NetstatType.Caption.copy(color = NetstatColors.TextMuted))
    Spacer(Modifier.height(2.dp))
    Text(value, style = NetstatType.Value)
}

// --- Previews ---

private val previewLeafCert = CertificateInfo(
    subject = "CN=api.example.com",
    issuer = "CN=R3, O=Let's Encrypt",
    validFrom = "2026-01-01T00:00:00Z",
    validTo = "2026-03-31T23:59:59Z",
    serialNumber = "04AF3B9C21D8",
    signatureAlgorithm = "SHA256withRSA",
    sha256Fingerprint = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99",
    sha1Fingerprint = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD",
    subjectAltNames = listOf("api.example.com", "www.example.com"),
)

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SecureBannerPreview() {
    NetstatTheme {
        SecureBanner(
            secure = true,
            tlsVersion = "TLSv1.3",
            alpn = "h2",
            cipher = "TLS_AES_128_GCM_SHA256",
            leaf = previewLeafCert,
            warnings = emptyList(),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun SecureBannerWarningsPreview() {
    NetstatTheme {
        SecureBanner(
            secure = false,
            tlsVersion = "TLSv1.2",
            alpn = null,
            cipher = null,
            leaf = previewLeafCert.copy(isExpired = true),
            warnings = listOf("Certificate is expired", "Weak cipher suite"),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun CertificateBlockPreview() {
    NetstatTheme { CertificateBlock(leaf = previewLeafCert) }
}
