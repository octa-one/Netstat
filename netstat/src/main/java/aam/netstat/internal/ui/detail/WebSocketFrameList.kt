package aam.netstat.internal.ui.detail

import aam.netstat.internal.data.db.WebSocketFrameEntity
import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SentColor = Color(0xFF2196F3)
private val ReceivedColor = Color(0xFF4CAF50)

@Composable
internal fun WebSocketFrameList(
    frames: List<WebSocketFrameEntity>,
    modifier: Modifier = Modifier,
) {
    var directionFilter by remember { mutableStateOf<String?>(null) }
    var opcodeFilter by remember { mutableStateOf<String?>(null) }

    val filteredFrames = remember(frames, directionFilter, opcodeFilter) {
        frames.filter { frame ->
            (directionFilter == null || frame.direction == directionFilter) &&
                (opcodeFilter == null || frame.opcode == opcodeFilter)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Filter bar
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = directionFilter == null,
                onClick = { directionFilter = null },
                label = { Text("All") },
            )
            FilterChip(
                selected = directionFilter == "sent",
                onClick = { directionFilter = if (directionFilter == "sent") null else "sent" },
                label = { Text("\u2191 Sent") },
            )
            FilterChip(
                selected = directionFilter == "received",
                onClick = { directionFilter = if (directionFilter == "received") null else "received" },
                label = { Text("\u2193 Received") },
            )
        }

        Text(
            text = "${filteredFrames.size} frames",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filteredFrames, key = { it.id }) { frame ->
                WebSocketFrameItem(frame)
            }
        }
    }
}

@Composable
private fun WebSocketFrameItem(frame: WebSocketFrameEntity) {
    val isSent = frame.direction == "sent"
    val dirColor = if (isSent) SentColor else ReceivedColor
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isSent) "\u2191" else "\u2193",
                    color = dirColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = frame.opcode.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = CodeFontFamily,
                    color = dirColor,
                    fontWeight = FontWeight.Bold,
                )
                if (frame.payloadSize > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatFrameSize(frame.payloadSize),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = timeFormat.format(Date(frame.timestamp)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (frame.opcode == "close") {
            Text(
                text = "Close ${frame.closeCode ?: ""} ${frame.closeReason ?: ""}".trim(),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = CodeFontFamily,
                maxLines = 1,
            )
        } else if (!frame.payloadPreview.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = frame.payloadPreview,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = CodeFontFamily,
                fontSize = 11.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    .padding(4.dp),
            )
        }
    }
    HorizontalDivider()
}

private fun formatFrameSize(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
    else -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
}
