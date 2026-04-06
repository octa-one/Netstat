package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.ui.theme.CodeFontFamily
import aam.netstat.internal.ui.theme.StatusGreen
import aam.netstat.internal.ui.theme.StatusRed
import aam.netstat.internal.ui.theme.StatusYellow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun TlsCertificateSection(
    tlsVersion: String?,
    cipherSuite: String?,
    certificateChainJson: String?,
) {
    if (tlsVersion == null && cipherSuite == null && certificateChainJson == null) return

    val certs = remember(certificateChainJson) { parseCertificateChain(certificateChainJson) }
    val isWeakCipher = TlsAnalyzer.isWeakCipher(cipherSuite)
    val isWeakProtocol = TlsAnalyzer.isWeakProtocol(tlsVersion)
    val hasExpiredCert = certs.any { it.isExpired }

    val lockColor = when {
        hasExpiredCert -> StatusRed
        isWeakCipher || isWeakProtocol -> StatusYellow
        else -> StatusGreen
    }

    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = lockColor, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("TLS / Certificate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            tlsVersion?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }

        // Warnings
        TlsAnalyzer.getProtocolWarning(tlsVersion)?.let { warning ->
            WarningBadge(warning)
        }
        TlsAnalyzer.getCipherWarning(cipherSuite)?.let { warning ->
            WarningBadge(warning)
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(start = 28.dp)) {
                tlsVersion?.let { TlsRow("Protocol", it) }
                cipherSuite?.let { TlsRow("Cipher Suite", it) }

                certs.forEachIndexed { index, cert ->
                    Spacer(Modifier.height(8.dp))
                    CertificateCard(cert, index)
                }
            }
        }
    }
}

@Composable
private fun CertificateCard(cert: CertificateInfo, index: Int) {
    var expanded by remember { mutableStateOf(index == 0) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (cert.isExpired) {
                    Icon(Icons.Default.Warning, contentDescription = "Expired", tint = StatusRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = extractCN(cert.subject),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (cert.isExpired) StatusRed else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column {
                    TlsRow("Subject", cert.subject)
                    TlsRow("Issuer", cert.issuer)
                    TlsRow("Valid From", cert.validFrom)
                    TlsRow("Valid To", cert.validTo + if (cert.isExpired) " (EXPIRED)" else "")
                    TlsRow("Serial", cert.serialNumber)
                    TlsRow("Algorithm", cert.signatureAlgorithm)
                    TlsRow("SHA-256", cert.sha256Fingerprint)
                    if (cert.subjectAltNames.isNotEmpty()) {
                        TlsRow("SANs", cert.subjectAltNames.joinToString(", "))
                    }
                }
            }
        }
    }
}

@Composable
private fun TlsRow(key: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = "$key: ",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = CodeFontFamily,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun WarningBadge(text: String) {
    Surface(
        color = StatusYellow.copy(alpha = 0.12f),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp, horizontal = 28.dp),
    ) {
        Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = StatusYellow, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun extractCN(dn: String): String {
    return dn.split(",").firstOrNull { it.trim().startsWith("CN=") }?.trim()?.removePrefix("CN=") ?: dn
}
