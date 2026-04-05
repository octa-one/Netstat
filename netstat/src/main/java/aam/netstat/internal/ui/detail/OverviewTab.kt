package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.ui.list.formatDuration
import aam.netstat.internal.ui.list.formatSize
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverviewTab(detail: TransactionDetail) {
    val request = detail.request
    val response = detail.response

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        SelectionContainer {
            Column {
                KeyValueRow("URL", request?.url ?: "-", selectable = true)
                KeyValueRow("Method", request?.method ?: "-")
                KeyValueRow("Protocol", request?.scheme?.uppercase() ?: "-")
                KeyValueRow("Status", response?.statusCode?.toString() ?: "Pending")
                response?.durationMs?.let { KeyValueRow("Duration", formatDuration(it)) }
                request?.size?.let { KeyValueRow("Request Size", formatSize(it)) }
                response?.size?.let { KeyValueRow("Response Size", formatSize(it)) }
                response?.tlsVersion?.let { KeyValueRow("TLS Version", it) }
                response?.cipherSuite?.let { KeyValueRow("Cipher Suite", it) }
                KeyValueRow(
                    "Timestamp",
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
                        .format(Date(detail.transaction.timestamp)),
                )
            }
        }

        if (detail.tags.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Text(
                "Tags",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow {
                detail.tags.forEach { tag ->
                    AssistChip(
                        onClick = {},
                        label = { Text(tag) },
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValueRow(key: String, value: String, selectable: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.3f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (selectable) CodeFontFamily else null,
            modifier = Modifier.weight(0.7f),
        )
    }
}
