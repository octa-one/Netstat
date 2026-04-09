package aam.netstat.internal.ui.detail

import aam.netstat.internal.di.webSocketFrameDetailFactory
import aam.netstat.internal.ui.list.formatSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import aam.netstat.internal.data.db.WebSocketFrameEntity
import aam.netstat.internal.ui.preview.PreviewData
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebSocketFrameDetailScreen(
    frameId: Long,
    onBack: () -> Unit,
    viewModel: WebSocketFrameDetailViewModel = viewModel(
        factory = webSocketFrameDetailFactory(frameId),
    ),
) {
    val frame by viewModel.frame.collectAsState(initial = null)
    val currentFrame = frame

    val directionLabel = when (currentFrame?.direction) {
        "sent" -> "Sent"
        "received" -> "Received"
        else -> currentFrame?.direction ?: ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (currentFrame != null) {
                            "$directionLabel ${currentFrame.opcode.uppercase()}"
                        } else "Loading...",
                        maxLines = 1,
                    )
                },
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
        if (currentFrame == null) {
            Box(
                Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(4.dp))
                KeyValueRow("Direction", directionLabel)
                KeyValueRow("Opcode", currentFrame.opcode.uppercase())
                KeyValueRow("Size", formatSize(currentFrame.payloadSize))
                KeyValueRow(
                    "Timestamp",
                    TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(currentFrame.timestamp)),
                )
                currentFrame.closeCode?.let {
                    KeyValueRow("Close Code", it.toString())
                }
                currentFrame.closeReason?.let {
                    KeyValueRow("Close Reason", it)
                }

                // Payload section
                SectionHeader("Payload")
                if (currentFrame.payloadRef != null) {
                    BodySection(
                        bodyRef = currentFrame.payloadRef,
                        contentType = null,
                        bodySize = currentFrame.payloadSize,
                        getBodyFile = viewModel::getBodyFile,
                        getBodyBytes = viewModel::getBodyBytes,
                    )
                } else {
                    StaticRow(label = "Body", value = "0B")
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebSocketFrameDetailContent(frame: WebSocketFrameEntity) {
    val directionLabel = when (frame.direction) {
        "sent" -> "Sent"
        "received" -> "Received"
        else -> frame.direction
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("$directionLabel ${frame.opcode.uppercase()}") },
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
            KeyValueRow("Direction", directionLabel)
            KeyValueRow("Opcode", frame.opcode.uppercase())
            KeyValueRow("Size", formatSize(frame.payloadSize))
            KeyValueRow(
                "Timestamp",
                TIMESTAMP_FORMAT.format(Instant.ofEpochMilli(frame.timestamp)),
            )
            frame.closeCode?.let { KeyValueRow("Close Code", it.toString()) }
            frame.closeReason?.let { KeyValueRow("Close Reason", it) }
            SectionHeader("Payload")
            if (frame.payloadRef != null) {
                StaticRow(label = "Body", value = formatSize(frame.payloadSize))
            } else {
                StaticRow(label = "Body", value = "0B")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WebSocketFrameDetailPreview() {
    NetstatTheme {
        WebSocketFrameDetailContent(frame = PreviewData.wsFrame)
    }
}

@Preview(showBackground = true)
@Composable
private fun WebSocketFrameClosePreview() {
    NetstatTheme {
        WebSocketFrameDetailContent(frame = PreviewData.wsCloseFrame)
    }
}
