package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.ui.theme.CodeFontFamily
import aam.netstat.internal.ui.theme.StatusRed
import aam.netstat.internal.ui.theme.StatusYellow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.collections.joinTo

@Composable
internal fun CertificateCard(cert: CertificateInfo, index: Int) {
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
internal fun TlsRow(key: String, value: String) {
    Text(
        modifier = Modifier.padding(vertical = 2.dp),
        text = buildAnnotatedString {
            withStyle(
                SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                append(key)
                append(":\u00A0")
            }
            append(value)
        },
        style = MaterialTheme.typography.labelSmall,
        fontFamily = CodeFontFamily,
    )
}

@Composable
internal fun WarningBadge(text: String) {
    Surface(
        color = StatusYellow.copy(alpha = 0.12f),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = StatusYellow, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

internal fun extractCN(dn: String): String {
    return dn.split(",").firstOrNull { it.trim().startsWith("CN=") }?.trim()?.removePrefix("CN=") ?: dn
}
