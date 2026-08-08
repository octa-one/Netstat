package aam.netstat.internal.ui.detail.cookies

import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CookieViewerScreen(
    transactionId: Long,
    onBack: () -> Unit,
) {
    val repository = NetstatDelegateImpl.component.repository()
    val detail by repository.getTransactionDetail(transactionId).collectAsState(initial = null)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cookies", style = NetstatType.ScreenTitle) },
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
        val currentDetail = detail
        if (currentDetail == null) {
            return@Scaffold
        }

        val sentCookies = remember(currentDetail) {
            CookieParser.parseCookieHeader(currentDetail.request?.headers)
        }
        val receivedCookies = remember(currentDetail) {
            CookieParser.parseSetCookieHeaders(currentDetail.response?.headers)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            if (sentCookies.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Sent Cookies (${sentCookies.size})",
                        style = NetstatType.CardTitle.copy(fontWeight = FontWeight.Bold),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                items(sentCookies) { (name, value) ->
                    Row(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            "$name = ",
                            style = NetstatType.Value.copy(
                                fontWeight = FontWeight.Bold,
                                color = NetstatColors.Accent,
                            ),
                        )
                        Text(value, style = NetstatType.Value)
                    }
                }
            }

            if (receivedCookies.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Received Cookies (${receivedCookies.size})",
                        style = NetstatType.CardTitle.copy(fontWeight = FontWeight.Bold),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                items(receivedCookies) { cookie ->
                    CookieCard(cookie)
                    Spacer(Modifier.height(8.dp))
                }
            }

            if (sentCookies.isEmpty() && receivedCookies.isEmpty()) {
                item {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        "No cookies found in this transaction.",
                        style = NetstatType.Body.copy(color = NetstatColors.TextMuted),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookieCard(cookie: ParsedCookie) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "${cookie.name} = ${cookie.value}",
                style = NetstatType.Value.copy(fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(6.dp))
            cookie.domain?.let { CookieAttr("Domain", it) }
            cookie.path?.let { CookieAttr("Path", it) }
            cookie.expires?.let { CookieAttr("Expires", it) }
            cookie.maxAge?.let { CookieAttr("Max-Age", "${it}s") }
            cookie.sameSite?.let { CookieAttr("SameSite", it) }

            FlowRow {
                if (cookie.secure) {
                    AssistChip(onClick = {}, label = { Text("Secure", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.padding(end = 4.dp))
                }
                if (cookie.httpOnly) {
                    AssistChip(onClick = {}, label = { Text("HttpOnly", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.padding(end = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun CookieAttr(key: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 1.dp)) {
        Text("$key: ", style = NetstatType.Caption.copy(fontWeight = FontWeight.Bold, color = NetstatColors.TextMuted))
        Text(value, style = NetstatType.Value.copy(fontSize = 11.sp))
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun CookieCardPreview() {
    NetstatTheme {
        CookieCard(
            ParsedCookie(
                name = "session_id",
                value = "abc123def456",
                domain = "api.example.com",
                path = "/",
                expires = "2026-12-31T23:59:59Z",
                secure = true,
                httpOnly = true,
                sameSite = "Lax",
            )
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun CookieCardMinimalPreview() {
    NetstatTheme { CookieCard(ParsedCookie(name = "theme", value = "dark")) }
}
