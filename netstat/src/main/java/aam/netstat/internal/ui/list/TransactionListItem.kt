package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.TransactionSummary
import aam.netstat.internal.ui.theme.CodeFontFamily
import aam.netstat.internal.ui.theme.StatusFailed
import aam.netstat.internal.ui.theme.StatusGray
import aam.netstat.internal.ui.theme.StatusGreen
import aam.netstat.internal.ui.theme.StatusRed
import aam.netstat.internal.ui.theme.StatusYellow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun TransactionListItem(
    summary: TransactionSummary,
    onClick: () -> Unit,
) {
    val isFailed = summary.status == "failed"
    val isWebSocket = summary.type == "websocket"
    val isFrame = summary.isFrame

    val frameSentColor = androidx.compose.ui.graphics.Color(0xFF2196F3)
    val frameReceivedColor = androidx.compose.ui.graphics.Color(0xFF4CAF50)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    isFailed -> Modifier.background(StatusFailed.copy(alpha = 0.06f))
                    isFrame -> Modifier.background(
                        (if (summary.status == "sent") frameSentColor else frameReceivedColor).copy(alpha = 0.04f)
                    )
                    else -> Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = if (isFrame) 32.dp else 16.dp, vertical = if (isFrame) 6.dp else 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        isFrame -> if (summary.status == "sent") "\u2191" else "\u2193"
                        isWebSocket -> "WS"
                        else -> summary.method ?: ""
                    },
                    style = if (isFrame) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    fontFamily = CodeFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isFrame -> if (summary.status == "sent") frameSentColor else frameReceivedColor
                        isFailed -> StatusFailed
                        isWebSocket -> wsStatusColor(summary.status)
                        else -> statusColor(summary.statusCode)
                    },
                )
                Spacer(Modifier.width(6.dp))
                if (isFrame) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = (summary.method ?: "").uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = if (summary.status == "sent") frameSentColor else frameReceivedColor,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = summary.host?.let { "$it${summary.path ?: ""}" } ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!summary.url.isNullOrBlank()) {
                            Text(
                                text = summary.url,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = CodeFontFamily,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Text(
                        text = summary.path ?: summary.url ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    isFrame -> {
                        val size = summary.requestSize ?: 0L
                        if (size > 0) {
                            Text(
                                text = formatSize(size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    isFailed -> Text(
                        text = summary.errorType ?: "Failed",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = StatusFailed,
                        maxLines = 1,
                    )
                    isWebSocket -> Text(
                        text = summary.status.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = wsStatusColor(summary.status),
                    )
                    else -> summary.statusCode?.let { code ->
                        Text(
                            text = code.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = CodeFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = statusColor(code),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                }
                summary.durationMs?.let { ms ->
                    if (ms > 0) {
                        if (!isFailed) Spacer(Modifier.width(4.dp))
                        Text(
                            text = formatDuration(ms),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (!isFrame) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = summary.host ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val totalSize = (summary.requestSize ?: 0L) + (summary.responseSize ?: 0L)
            if (totalSize > 0) {
                Text(
                    text = formatSize(totalSize),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val tagList = summary.tagList()
        if (!isFrame && tagList.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tagList.forEach { tag ->
                    AssistChip(
                        onClick = {},
                        label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
    HorizontalDivider()
}

private val WsOpenColor = androidx.compose.ui.graphics.Color(0xFF2196F3)

private fun wsStatusColor(status: String): androidx.compose.ui.graphics.Color {
    return when (status) {
        "open" -> WsOpenColor
        "connecting" -> StatusYellow
        "closing" -> StatusYellow
        "closed" -> StatusGray
        "failed" -> StatusFailed
        else -> StatusGray
    }
}

private fun statusColor(code: Int?): androidx.compose.ui.graphics.Color {
    return when {
        code == null -> StatusGray
        code in 200..299 -> StatusGreen
        code in 300..399 -> StatusYellow
        code >= 400 -> StatusRed
        else -> StatusGray
    }
}

internal fun formatDuration(ms: Long): String = when {
    ms < 1000 -> "${ms}ms"
    ms < 60_000 -> "%.1fs".format(ms / 1000.0)
    else -> "${ms / 60_000}m ${(ms % 60_000) / 1000}s"
}

internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
    else -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
}
