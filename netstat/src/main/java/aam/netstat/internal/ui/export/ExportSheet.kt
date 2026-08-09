package aam.netstat.internal.ui.export

import aam.netstat.internal.di.exportFactory
import aam.netstat.internal.export.ExportFormat
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.list.FilterState
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import okio.buffer
import okio.sink
import java.io.File

/**
 * The export sheet of design 2i: one row per format with its icon tile, what the format is good
 * for and an estimated size. Tapping a row exports immediately — cURL copies to the clipboard,
 * the file formats open the Android share sheet — and the footer names the scope being exported.
 */
@Composable
internal fun ExportSheet(
    transactionIds: List<Long>? = null,
    filterState: FilterState? = null,
    onDismiss: () -> Unit,
    onExported: (String) -> Unit = {},
    viewModel: ExportViewModel = viewModel(factory = exportFactory()),
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(transactionIds, filterState) { viewModel.estimate(transactionIds, filterState) }

    NetstatSheet(
        title = "Export",
        onDismiss = onDismiss,
        footer = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = NetstatColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "${scopeLabel(transactionIds)} · opens the Android share sheet",
                    style = NetstatType.Body.copy(fontSize = 12.sp, lineHeight = 17.sp, color = NetstatColors.TextMuted),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) {
            ExportFormat.entries.forEach { format ->
                ExportFormatRow(
                    format = format,
                    size = viewModel.sizes[format],
                    enabled = !viewModel.exporting,
                    onClick = {
                        viewModel.export(transactionIds, filterState, format) { text ->
                            if (format == ExportFormat.CURL) {
                                clipboardManager.setText(AnnotatedString(text))
                                onExported("cURL command copied")
                            } else {
                                shareText(context, text, format)
                                onExported("${formatLabel(format)} exported")
                            }
                            onDismiss()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ExportFormatRow(
    format: ExportFormat,
    size: Long?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(NetstatColors.Card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                formatIcon(format),
                contentDescription = null,
                tint = NetstatColors.TextSecondary,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(formatLabel(format), style = NetstatType.CardTitle.copy(fontSize = 14.5.sp))
            Text(
                formatDescription(format),
                style = NetstatType.Body.copy(fontSize = 11.5.sp, color = NetstatColors.TextMuted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (format != ExportFormat.CURL && size != null) {
            Text(
                formatSize(size),
                style = NetstatType.Meta.copy(fontSize = 11.sp, color = NetstatColors.TextFaint),
            )
        }
    }
}

/** The design's row labels — [ExportFormat.displayName] uses title case for two of them. */
private fun formatLabel(format: ExportFormat): String = when (format) {
    ExportFormat.HAR -> "HAR"
    ExportFormat.CURL -> "cURL"
    ExportFormat.POSTMAN -> "Postman collection"
    ExportFormat.PLAIN_TEXT -> "Plain text"
    ExportFormat.JSON -> "JSON"
}

private fun formatDescription(format: ExportFormat): String = when (format) {
    ExportFormat.HAR -> "Opens in Chrome DevTools or Charles"
    ExportFormat.CURL -> "Single command, copied to the clipboard"
    ExportFormat.POSTMAN -> "Importable collection JSON"
    ExportFormat.PLAIN_TEXT -> "Human-readable transcript"
    ExportFormat.JSON -> "Raw transaction record"
}

private fun formatIcon(format: ExportFormat): ImageVector = when (format) {
    ExportFormat.HAR -> Icons.Default.Description
    ExportFormat.CURL -> Icons.Default.Terminal
    ExportFormat.POSTMAN -> Icons.Default.Inventory2
    ExportFormat.PLAIN_TEXT -> Icons.AutoMirrored.Filled.Notes
    ExportFormat.JSON -> Icons.Default.DataObject
}

/** "This transaction" / "12 transactions" / "Filtered list" — the footer's scope note. */
private fun scopeLabel(transactionIds: List<Long>?): String = when {
    transactionIds == null -> "Filtered list"
    transactionIds.size == 1 -> "This transaction"
    else -> "${transactionIds.size} transactions"
}

private fun shareText(context: Context, text: String, format: ExportFormat) {
    val exportDir = File(context.cacheDir, "netstat_exports").apply { mkdirs() }
    val file = File(exportDir, "netstat_export.${format.extension}")
    file.sink().buffer().use { it.writeUtf8(text) }

    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.netstat.fileprovider",
        file,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = format.mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Export as ${format.displayName}"))
}

// --- Previews ---

// ModalBottomSheet can't render in a static preview, so the format rows are previewed inline.
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun ExportSheetRowsPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Screen)) {
            Text(
                "Export",
                style = NetstatType.Wordmark.copy(fontSize = 21.sp),
                modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 14.dp),
            )
            ExportFormatRow(ExportFormat.HAR, size = 24_000L, enabled = true, onClick = {})
            ExportFormatRow(ExportFormat.CURL, size = null, enabled = true, onClick = {})
            ExportFormatRow(ExportFormat.POSTMAN, size = 26_000L, enabled = true, onClick = {})
            ExportFormatRow(ExportFormat.PLAIN_TEXT, size = 18_000L, enabled = true, onClick = {})
            ExportFormatRow(ExportFormat.JSON, size = 25_000L, enabled = true, onClick = {})
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = NetstatColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        "This transaction · opens the Android share sheet",
                        style = NetstatType.Body.copy(fontSize = 12.sp, color = NetstatColors.TextMuted),
                    )
                }
            }
        }
    }
}
