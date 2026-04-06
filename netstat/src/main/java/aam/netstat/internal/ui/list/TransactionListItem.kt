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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun TransactionListItem(
    summary: TransactionSummary,
    onClick: () -> Unit,
    searchQuery: String? = null,
) {
    val isFailed = summary.status == "failed"
    val isInProgress = summary.status == "in_progress"
    val highlightColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isFailed) Modifier.background(StatusFailed.copy(alpha = 0.06f)) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    text = highlightText(summary.method ?: "", searchQuery, highlightColor),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = CodeFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isFailed -> StatusFailed
                        isInProgress -> StatusGray
                        else -> statusColor(summary.statusCode)
                    },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = highlightText(summary.path ?: summary.url ?: "", searchQuery, highlightColor),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    isInProgress -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    isFailed -> Text(
                        text = summary.errorType ?: "Failed",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = CodeFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = StatusFailed,
                        maxLines = 1,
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
                if (!isInProgress) {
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
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = highlightText(summary.host ?: "", searchQuery, highlightColor),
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
        if (tagList.isNotEmpty()) {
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

private fun highlightText(text: String, query: String?, highlightColor: Color): AnnotatedString {
    if (query.isNullOrBlank() || text.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val lowerText = text.lowercase()
        val lowerQuery = query.lowercase()
        var start = 0
        while (true) {
            val index = lowerText.indexOf(lowerQuery, start)
            if (index < 0) break
            addStyle(SpanStyle(background = highlightColor, fontWeight = FontWeight.Bold), index, index + query.length)
            start = index + query.length
        }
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

@Preview(showBackground = true)
@Composable
private fun TransactionListItemSuccessPreview() {
    NetstatTheme {
        TransactionListItem(summary = PreviewData.summary200, onClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionListItemPostPreview() {
    NetstatTheme {
        TransactionListItem(summary = PreviewData.summaryPost, onClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionListItem404Preview() {
    NetstatTheme {
        TransactionListItem(summary = PreviewData.summary404, onClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionListItemInProgressPreview() {
    NetstatTheme {
        TransactionListItem(summary = PreviewData.summaryInProgress, onClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TransactionListItemFailedPreview() {
    NetstatTheme {
        TransactionListItem(summary = PreviewData.summaryFailed, onClick = {})
    }
}
