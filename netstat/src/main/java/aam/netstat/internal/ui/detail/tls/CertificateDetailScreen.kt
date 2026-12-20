package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatFieldGroupCard
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Design 1v — one certificate of the presented chain, opened from a chain row on the
 * Security screen. Every field here comes from the serialized chain; nothing is re-derived
 * from the live connection.
 */
@Composable
internal fun CertificateDetailScreen(
    transactionId: Long,
    chainIndex: Int,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val sections by viewModel.sections.collectAsState()
    val certs = sections.certificates
    val cert = certs.getOrNull(chainIndex)
    NetstatDetailScaffold(
        title = cert?.let { extractCN(it.subject) } ?: "Certificate",
        subtitle = cert?.let { chainRole(chainIndex, certs.lastIndex) },
        onBack = onBack,
        loading = !sections.loaded,
    ) { innerPadding ->
        when {
            cert == null -> Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("Certificate is no longer available", color = NetstatColors.TextTertiary)
            }
            else -> CertificateDetailContent(
                cert = cert,
                certs = certs,
                chainIndex = chainIndex,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        }
    }
}

@Composable
private fun CertificateDetailContent(
    cert: CertificateInfo,
    certs: List<CertificateInfo>,
    chainIndex: Int,
    modifier: Modifier = Modifier,
) {
    val copy = rememberCopyAction()
    val validity = remember(cert) { computeValidity(cert.validFrom, cert.validTo) }
    val expired = cert.isExpired || validity?.expired == true
    val expiringSoon = !expired && validity != null && validity.daysRemaining <= EXPIRING_SOON_DAYS

    NetstatCardColumn(modifier = modifier) {
        StateBanner(
            tone = when {
                expired -> BannerTone.Error
                expiringSoon -> BannerTone.Warning
                else -> BannerTone.Success
            },
            title = when {
                expired -> "Certificate expired"
                expiringSoon -> "Expires soon"
                else -> "Chain verified"
            },
            subtitle = chainSummary(certs, chainIndex),
            icon = if (expired || expiringSoon) Icons.Outlined.GppMaybe else Icons.Outlined.Shield,
        )

        NetstatFieldGroupCard("Subject") {
            LabeledMonoValue("Common name", "CN = ${extractCN(cert.subject)}")
            extractOrg(cert.subject)?.let { org -> LabeledMonoValue("Organisation", org) }
            LabeledMonoValue("Issued by", issuerLabel(cert.issuer))
        }

        NetstatFieldGroupCard("Key & signature") {
            LabeledMonoValue("Public key", cert.publicKeyAlgorithm.ifBlank { "—" })
            LabeledMonoValue("Signature", cert.signatureAlgorithm.ifBlank { "—" })
            LabeledMonoValue("Serial", formatSerial(cert.serialNumber))
        }

        if (cert.subjectAltNames.isNotEmpty()) SanCard(cert.subjectAltNames)

        FingerprintsCard(cert) { label, value ->
            copy(value)
        }

        ValidityCard(cert, validity, expired)
    }
}

/** "R3 · Let's Encrypt, anchored at ISRG Root X1" — who signed this cert and where it terminates. */
private fun chainSummary(certs: List<CertificateInfo>, index: Int): String {
    val cert = certs.getOrNull(index) ?: return ""
    val issuer = issuerLabel(cert.issuer)
    val root = certs.lastOrNull()?.let { extractCN(it.subject) }
    return when {
        cert.issuer == cert.subject -> "self-signed · trust anchor"
        root != null && index < certs.lastIndex -> "$issuer, anchored at $root"
        else -> issuer
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SanCard(sans: List<String>, modifier: Modifier = Modifier) {
    NetstatFieldGroupCard("Subject alternative names", modifier = modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sans.forEach { san ->
                Text(
                    san,
                    style = NetstatType.Chip,
                    modifier = Modifier.clip(NetstatShapes.Chip).background(NetstatColors.ChipBg)
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun FingerprintsCard(
    cert: CertificateInfo,
    modifier: Modifier = Modifier,
    onCopy: (String, String) -> Unit,
) {
    // Two digests, chosen when this screen was written: nothing to count, nothing to collapse.
    NetstatFieldGroupCard("Fingerprints", modifier = modifier) {
        FingerprintRow(
            "SHA-256",
            cert.sha256Fingerprint,
            onCopy = { onCopy("SHA-256", cert.sha256Fingerprint) },
        )
        FingerprintRow(
            "SHA-1",
            cert.sha1Fingerprint,
            onCopy = { onCopy("SHA-1", cert.sha1Fingerprint) },
        )
    }
}

@Composable
private fun ValidityCard(
    cert: CertificateInfo,
    validity: Validity?,
    expired: Boolean,
    modifier: Modifier = Modifier,
) {
    val (fromLabel, toLabel) = remember(cert) { formatValidityRange(cert.validFrom, cert.validTo) }
    val tone = validityTone(validity, expired)
    val textTone = validityTextTone(validity, expired)
    // Only a cert in trouble tints its figures; a healthy one keeps the neutral scale.
    val toned = expired || (validity != null && validity.daysRemaining <= EXPIRING_SOON_DAYS)
    NetstatFieldGroupCard(
        label = "Validity",
        modifier = modifier,
        trailing = {
            Text(
                daysLeftLabel(validity, expired),
                style = NetstatType.Meta.copy(color = if (toned) textTone else NetstatColors.TextPrimary),
            )
        },
    ) {
        // The bar and the two dates under it are one figure, not two values, so they keep their
        // own tighter gap inside the card's rhythm.
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            ValidityBar(progress = if (expired) 1f else (validity?.progress ?: 0.5f), tone = tone)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(fromLabel, style = NetstatType.Meta.copy(fontSize = 11.sp))
                Text(
                    toLabel,
                    style = NetstatType.Meta.copy(fontSize = 11.sp, color = if (toned) textTone else NetstatColors.TextMuted),
                )
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun CertificateDetailContentPreview() {
    NetstatTheme {
        CertificateDetailContent(
            cert = previewLeafCert,
            certs = previewChain,
            chainIndex = 0,
            modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 900)
@Composable
private fun CertificateDetailRootPreview() {
    NetstatTheme {
        CertificateDetailContent(
            cert = previewChain[2],
            certs = previewChain,
            chainIndex = 2,
            modifier = Modifier.fillMaxWidth().background(NetstatColors.Screen),
        )
    }
}
