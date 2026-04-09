package aam.netstat.internal.ui.detail.cookies

import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.ui.theme.CodeFontFamily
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
                title = { Text("Cookies") },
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
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                items(sentCookies) { (name, value) ->
                    Row(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            "$name = ",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                        )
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
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                style = MaterialTheme.typography.bodySmall,
                fontFamily = CodeFontFamily,
                fontWeight = FontWeight.Bold,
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
        Text("$key: ", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, fontFamily = CodeFontFamily)
    }
}
