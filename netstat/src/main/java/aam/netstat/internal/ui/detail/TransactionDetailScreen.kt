package aam.netstat.internal.ui.detail

import android.net.Uri
import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.ui.detail.cookies.CookieParser
import aam.netstat.internal.ui.export.ExportSheet
import aam.netstat.internal.ui.list.formatDuration
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.theme.StatusFailed
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TransactionDetailScreen(
    transactionId: Long,
    onBack: () -> Unit,
    onNavigateToCookies: (Long) -> Unit = {},
    onNavigateToHeaders: (type: String) -> Unit = {},
    onNavigateToBody: (type: String) -> Unit = {},
    onNavigateToTls: () -> Unit = {},
    onNavigateToQueryParams: () -> Unit = {},
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val currentDetail = detail
    var showExportSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentDetail?.let {
                            "${it.request?.method ?: ""} ${it.request?.path ?: ""}"
                        } ?: "Loading...",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showExportSheet = true }) {
                        Icon(Icons.Default.Share, contentDescription = "Export")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { innerPadding ->
        if (currentDetail == null) {
            Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            val request = currentDetail.request
            val response = currentDetail.response
            val isFailed = currentDetail.transaction.status == "failed"

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState()),
            ) {
                // Summary section
                Spacer(Modifier.height(4.dp))
                KeyValueRow("URL", request?.url ?: "-", monospace = true)
                KeyValueRow("Method", request?.method ?: "-")
                KeyValueRow("Protocol", request?.scheme?.uppercase() ?: "-")
                KeyValueRow("Status", when (currentDetail.transaction.status) {
                    "failed" -> "Failed"
                    "error" -> response?.statusCode?.toString() ?: "Error"
                    else -> response?.statusCode?.toString() ?: "Pending"
                })
                response?.durationMs?.let { if (it > 0) KeyValueRow("Duration", formatDuration(it)) }
                KeyValueRow(
                    "Timestamp",
                    TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(currentDetail.transaction.timestamp)),
                )

                // TLS drill-in row
                response?.tlsVersion?.let { tlsVersion ->
                    DrillInRow(
                        label = "TLS",
                        value = tlsVersion,
                        onClick = onNavigateToTls,
                    )
                }

                // Cookies drill-in row
                val cookieCount = remember(currentDetail) {
                    val sent = CookieParser.parseCookieHeader(currentDetail.request?.headers).size
                    val received = CookieParser.parseSetCookieHeaders(currentDetail.response?.headers).size
                    sent + received
                }
                if (cookieCount > 0) {
                    DrillInRow(
                        label = "Cookies",
                        value = "$cookieCount cookies",
                        onClick = { onNavigateToCookies(transactionId) },
                    )
                }

                // Error section
                if (isFailed) {
                    Spacer(Modifier.height(4.dp))
                    currentDetail.transaction.errorType?.let {
                        KeyValueRow("Error Type", it)
                    }
                    currentDetail.transaction.errorMessage?.let {
                        KeyValueRow("Error Message", it)
                    }
                    ErrorExplanations.getExplanation(currentDetail.transaction.errorType)?.let { explanation ->
                        Surface(
                            color = StatusFailed.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = explanation,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }

                // Tags
                if (currentDetail.tags.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        currentDetail.tags.forEach { tag ->
                            AssistChip(
                                onClick = {},
                                label = { Text(tag) },
                                modifier = Modifier.padding(end = 4.dp),
                            )
                        }
                    }
                }

                // Request section
                SectionHeader("Request")
                val requestHeaderCount = remember(request?.headers) {
                    HeaderParser.parse(request?.headers).size
                }
                if (requestHeaderCount > 0) {
                    DrillInRow(
                        label = "Headers",
                        value = "$requestHeaderCount items",
                        onClick = { onNavigateToHeaders("request") },
                    )
                }
                val queryParamCount = remember(request?.url) {
                    try {
                        val url = request?.url ?: ""
                        if ("?" in url) Uri.parse(url).queryParameterNames.size else 0
                    } catch (_: Exception) { 0 }
                }
                if (queryParamCount > 0) {
                    DrillInRow(
                        label = "Query Params",
                        value = "$queryParamCount params",
                        onClick = onNavigateToQueryParams,
                    )
                }
                if (request?.bodyRef != null) {
                    DrillInRow(
                        label = "Body",
                        value = formatSize(request.size),
                        onClick = { onNavigateToBody("request") },
                    )
                } else {
                    StaticRow(label = "Body", value = "0B")
                }

                // Response section
                SectionHeader("Response")
                val responseHeaderCount = remember(response?.headers) {
                    HeaderParser.parse(response?.headers).size
                }
                if (responseHeaderCount > 0) {
                    DrillInRow(
                        label = "Headers",
                        value = "$responseHeaderCount items",
                        onClick = { onNavigateToHeaders("response") },
                    )
                }
                if (response?.bodyRef != null) {
                    DrillInRow(
                        label = "Body",
                        value = formatSize(response.size),
                        onClick = { onNavigateToBody("response") },
                    )
                } else {
                    StaticRow(label = "Body", value = "0B")
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showExportSheet) {
        ExportSheet(
            transactionIds = listOf(transactionId),
            onDismiss = { showExportSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TransactionDetailContent(
    detail: TransactionDetail,
    onNavigateToHeaders: (type: String) -> Unit = {},
    onNavigateToBody: (type: String) -> Unit = {},
    onNavigateToTls: () -> Unit = {},
    onNavigateToCookies: () -> Unit = {},
    onNavigateToQueryParams: () -> Unit = {},
) {
    val request = detail.request
    val response = detail.response
    val isFailed = detail.transaction.status == "failed"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "${request?.method ?: ""} ${request?.path ?: ""}",
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {}) {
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
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(4.dp))
            KeyValueRow("URL", request?.url ?: "-", monospace = true)
            KeyValueRow("Method", request?.method ?: "-")
            KeyValueRow("Protocol", request?.scheme?.uppercase() ?: "-")
            KeyValueRow("Status", when (detail.transaction.status) {
                "failed" -> "Failed"
                "error" -> response?.statusCode?.toString() ?: "Error"
                else -> response?.statusCode?.toString() ?: "Pending"
            })
            response?.durationMs?.let { if (it > 0) KeyValueRow("Duration", formatDuration(it)) }
            KeyValueRow(
                "Timestamp",
                TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(detail.transaction.timestamp)),
            )
            response?.tlsVersion?.let { tlsVersion ->
                DrillInRow(label = "TLS", value = tlsVersion, onClick = onNavigateToTls)
            }
            if (isFailed) {
                Spacer(Modifier.height(4.dp))
                detail.transaction.errorType?.let { KeyValueRow("Error Type", it) }
                detail.transaction.errorMessage?.let { KeyValueRow("Error Message", it) }
                ErrorExplanations.getExplanation(detail.transaction.errorType)?.let { explanation ->
                    Surface(
                        color = StatusFailed.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(text = explanation, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            if (detail.tags.isNotEmpty()) {
                FlowRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    detail.tags.forEach { tag ->
                        AssistChip(onClick = {}, label = { Text(tag) }, modifier = Modifier.padding(end = 4.dp))
                    }
                }
            }
            SectionHeader("Request")
            val requestHeaderCount = remember(request?.headers) { HeaderParser.parse(request?.headers).size }
            if (requestHeaderCount > 0) {
                DrillInRow(label = "Headers", value = "$requestHeaderCount items", onClick = { onNavigateToHeaders("request") })
            }
            val queryParamCount = remember(request?.url) {
                try { val url = request?.url ?: ""; if ("?" in url) Uri.parse(url).queryParameterNames.size else 0 } catch (_: Exception) { 0 }
            }
            if (queryParamCount > 0) {
                DrillInRow(label = "Query Params", value = "$queryParamCount params", onClick = onNavigateToQueryParams)
            }
            if (request?.bodyRef != null) {
                DrillInRow(label = "Body", value = formatSize(request.size), onClick = { onNavigateToBody("request") })
            } else {
                StaticRow(label = "Body", value = "0B")
            }
            SectionHeader("Response")
            val responseHeaderCount = remember(response?.headers) { HeaderParser.parse(response?.headers).size }
            if (responseHeaderCount > 0) {
                DrillInRow(label = "Headers", value = "$responseHeaderCount items", onClick = { onNavigateToHeaders("response") })
            }
            if (response?.bodyRef != null) {
                DrillInRow(label = "Body", value = formatSize(response.size), onClick = { onNavigateToBody("response") })
            } else {
                StaticRow(label = "Body", value = "0B")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionDetailPreview() {
    NetstatTheme {
        TransactionDetailContent(detail = PreviewData.detail)
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionDetailPostPreview() {
    NetstatTheme {
        TransactionDetailContent(detail = PreviewData.postDetail)
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionDetailFailedPreview() {
    NetstatTheme {
        TransactionDetailContent(detail = PreviewData.failedDetail)
    }
}
