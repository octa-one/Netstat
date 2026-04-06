package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketDirectionStats
import aam.netstat.internal.ui.list.formatDuration
import aam.netstat.internal.ui.list.formatSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun WebSocketAnalytics(
    stats: List<WebSocketDirectionStats>,
    connectionDurationMs: Long?,
) {
    val sentStats = stats.find { it.direction == "sent" }
    val receivedStats = stats.find { it.direction == "received" }

    Column {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        Text(
            "WebSocket Analytics",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        connectionDurationMs?.let {
            AnalyticsRow("Connection Duration", formatDuration(it))
        }
        AnalyticsRow("Frames Sent", sentStats?.count?.toString() ?: "0")
        AnalyticsRow("Frames Received", receivedStats?.count?.toString() ?: "0")
        AnalyticsRow("Data Sent", sentStats?.totalSize?.let { formatSize(it) } ?: "0B")
        AnalyticsRow("Data Received", receivedStats?.totalSize?.let { formatSize(it) } ?: "0B")
    }
}

@Composable
private fun AnalyticsRow(key: String, value: String) {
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
            modifier = Modifier.weight(0.4f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.6f),
        )
    }
}
