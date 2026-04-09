package aam.netstat.internal.ui.detail.tls

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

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
    val currentDetail = detail ?: return
    val response = currentDetail.response

    val tlsVersion = response?.tlsVersion
    val cipherSuite = response?.cipherSuite
    val certs = remember(response?.certificateChain) { parseCertificateChain(response?.certificateChain) }
    val isWeakCipher = TlsAnalyzer.isWeakCipher(cipherSuite)
    val isWeakProtocol = TlsAnalyzer.isWeakProtocol(tlsVersion)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("TLS / Certificate") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            tlsVersion?.let { TlsRow("Protocol", it) }
            cipherSuite?.let { TlsRow("Cipher Suite", it) }

            TlsAnalyzer.getProtocolWarning(tlsVersion)?.let { warning ->
                Spacer(Modifier.height(8.dp))
                WarningBadge(warning)
            }
            TlsAnalyzer.getCipherWarning(cipherSuite)?.let { warning ->
                Spacer(Modifier.height(8.dp))
                WarningBadge(warning)
            }

            certs.forEachIndexed { index, cert ->
                Spacer(Modifier.height(12.dp))
                CertificateCard(cert, index)
            }

            if (tlsVersion == null && cipherSuite == null && certs.isEmpty()) {
                Text(
                    text = "No TLS information available",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true)
@Composable
private fun TlsDetailScreenPreview() {
    NetstatTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("TLS / Certificate") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                TlsRow("Protocol", "TLS 1.3")
                TlsRow("Cipher Suite", "TLS_AES_128_GCM_SHA256")
                Spacer(Modifier.height(12.dp))
                CertificateCard(
                    CertificateInfo(
                        subject = "CN=api.example.com,O=Example Inc,L=San Francisco,ST=CA,C=US",
                        issuer = "CN=Let's Encrypt Authority X3,O=Let's Encrypt,C=US",
                        validFrom = "2026-01-01",
                        validTo = "2026-12-31",
                        serialNumber = "03:a1:b2:c3:d4",
                        signatureAlgorithm = "SHA256withRSA",
                        sha256Fingerprint = "AB:CD:EF:01:23:45:67:89",
                        sha1Fingerprint = "AA:BB:CC:DD",
                        subjectAltNames = listOf("api.example.com", "*.example.com"),
                        isExpired = false,
                        version = 3,
                    ),
                    index = 0,
                )
            }
        }
    }
}
