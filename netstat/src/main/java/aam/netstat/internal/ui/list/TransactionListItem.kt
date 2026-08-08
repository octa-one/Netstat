package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.TransactionSummary
import aam.netstat.internal.ui.common.MethodBadge
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.StatusBadge
import aam.netstat.internal.ui.common.TagChip
import aam.netstat.internal.ui.theme.MetaText
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.statusColors
import aam.netstat.internal.ui.theme.wsDirectionColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.layout.Column
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

@Composable
internal fun TransactionListItem(
    summary: TransactionSummary,
    onClick: () -> Unit,
    searchQuery: String? = null,
) {
    val isFailed = summary.status == "failed"
    val method = if (summary.isFrame) "WS" else (summary.method ?: "")
    val searchActive = !searchQuery.isNullOrBlank()

    NetstatCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Row 1 — method, path, status
        Row(verticalAlignment = Alignment.CenterVertically) {
            MethodBadge(method)
            Spacer(Modifier.width(8.dp))
            Text(
                text = highlightText(summary.path ?: summary.url ?: "", searchQuery),
                style = if (searchActive) NetstatType.Value else NetstatType.CardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            when {
                // WS frame rows: a RECV/SENT direction badge in place of the status slot.
                summary.isFrame -> WsDirectionBadge(summary.status)
                // Search results (1h): bare colored status text, no chip background.
                searchActive -> BareStatusText(summary.statusCode, summary.status)
                else -> StatusBadge(statusCode = summary.statusCode, status = summary.status)
            }
        }

        Spacer(Modifier.height(9.dp))

        // Row 2 — host · size · time  +  tags
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = highlightText(summary.host ?: "", searchQuery),
                style = NetstatType.Meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val totalSize = (summary.requestSize ?: 0L) + (summary.responseSize ?: 0L)
            if (totalSize > 0) {
                MetaDot()
                MetaText(formatSize(totalSize))
            }
            MetaDot()
            MetaText(CLOCK_FORMAT.format(Instant.ofEpochMilli(summary.timestamp)))
            Spacer(Modifier.weight(1f))
            val tags = summary.tagList()
            tags.take(2).forEach { tag ->
                Spacer(Modifier.width(6.dp))
                TagChip(tag, compact = true)
            }
        }

        // Failure banner
        if (isFailed) {
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(NetstatShapes.Chip)
                    .background(NetstatColors.ErrorRowBg)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = NetstatColors.Error,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = summary.errorType ?: summary.errorMessage ?: "Request failed",
                    fontFamily = MonoFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = NetstatColors.Error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** RECV/SENT direction badge for a WebSocket frame row (design 1b). */
@Composable
private fun WsDirectionBadge(direction: String?) {
    val role = wsDirectionColors(direction)
    val isSent = direction?.lowercase() in setOf("sent", "send", "outgoing")
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(role.container)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (isSent) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
            contentDescription = null,
            tint = role.content,
            modifier = Modifier.size(11.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = if (isSent) "SENT" else "RECV",
            style = NetstatType.Badge.copy(color = role.content),
        )
    }
}

/** Bare colored status text (no chip) used in search-result rows (design 1h). */
@Composable
private fun BareStatusText(statusCode: Int?, status: String) {
    val role = statusColors(statusCode, status)
    val label = when {
        status == "failed" -> "FAILED"
        status == "in_progress" || statusCode == null -> "···"
        else -> statusCode.toString()
    }
    Text(
        text = label,
        style = NetstatType.BadgeLarge.copy(color = role.content),
        maxLines = 1,
    )
}

@Composable
private fun MetaDot() {
    Text(" · ", fontSize = 12.sp, color = NetstatColors.Outline)
}

private fun highlightText(text: String, query: String?): AnnotatedString {
    if (query.isNullOrBlank() || text.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val lowerText = text.lowercase()
        val lowerQuery = query.lowercase()
        var start = 0
        while (true) {
            val index = lowerText.indexOf(lowerQuery, start)
            if (index < 0) break
            addStyle(
                SpanStyle(background = NetstatColors.SearchHighlight),
                index,
                index + query.length,
            )
            start = index + query.length
        }
    }
}

internal fun formatDuration(ms: Long): String = when {
    ms < 1000 -> "${ms}ms"
    ms < 60_000 -> "%.1fs".format(ms / 1000.0)
    else -> "${ms / 60_000}m ${(ms % 60_000) / 1000}s"
}

internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemSuccessPreview() {
    NetstatTheme { NetstatListPreviewFrame { TransactionListItem(summary = PreviewData.summary200, onClick = {}) } }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemPostPreview() {
    NetstatTheme { NetstatListPreviewFrame { TransactionListItem(summary = PreviewData.summaryPost, onClick = {}) } }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItem404Preview() {
    NetstatTheme { NetstatListPreviewFrame { TransactionListItem(summary = PreviewData.summary404, onClick = {}) } }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun TransactionListItemFailedPreview() {
    NetstatTheme { NetstatListPreviewFrame { TransactionListItem(summary = PreviewData.summaryFailed, onClick = {}) } }
}

@Composable
private fun NetstatListPreviewFrame(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .background(NetstatColors.Screen)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}
