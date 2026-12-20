package aam.netstat.internal.ui.export

import aam.netstat.internal.di.exportFactory
import aam.netstat.internal.export.ExportFormat
import aam.netstat.internal.ui.common.IconTile
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatSheet
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.scrollEdge
import aam.netstat.internal.ui.list.FilterState
import aam.netstat.internal.ui.list.narrowsRows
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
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
    viewModel: ExportViewModel = viewModel(factory = exportFactory()),
) {
    val context = LocalContext.current
    val copy = rememberCopyAction()
    val snackbar = LocalNetstatSnackbar.current

    LaunchedEffect(transactionIds, filterState) { viewModel.estimate(transactionIds, filterState) }

    val close = {
        viewModel.close()
        onDismiss()
    }
    LaunchedEffect(viewModel.finished) {
        val finished = viewModel.finished ?: return@LaunchedEffect
        when (val outcome = finished.outcome) {
            is ExportOutcome.Text -> copy(outcome.text)
            is ExportOutcome.Saved -> shareFile(context, outcome.file, finished.format)
            ExportOutcome.Nothing -> snackbar.show("Nothing here has a cURL command", showCheck = false)
            ExportOutcome.Failed ->
                snackbar.show("Export failed. The device may be out of space.", showCheck = false)
        }
        close()
    }

    NetstatSheet(
        title = "Export",
        onDismiss = close,
        footer = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = NetstatColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "${scopeLabel(transactionIds, filterState)} · opens the Android share sheet",
                    style = NetstatType.Body.copy(fontSize = 12.sp, lineHeight = 17.sp, color = NetstatColors.TextMuted),
                )
            }
        },
    ) {
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxWidth().scrollEdge(scroll).verticalScroll(scroll).padding(bottom = 10.dp)) {
            ExportFormat.entries.forEach { format ->
                ExportFormatRow(
                    format = format,
                    size = viewModel.sizes[format],
                    enabled = !viewModel.exporting,
                    onClick = {
                        viewModel.export(transactionIds, filterState, format)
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
        IconTile(formatIcon(format), tint = NetstatColors.TextSecondary, background = NetstatColors.Card)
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
    ExportFormat.CURL -> "Ready to run, copied to the clipboard"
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

/** "This transaction" / "12 transactions" / "Whole list" / "Filtered list" — the footer's scope note. */
private fun scopeLabel(transactionIds: List<Long>?, filterState: FilterState?): String = when {
    transactionIds == null -> if (filterState == null || !filterState.narrowsRows()) "Whole list" else "Filtered list"
    transactionIds.size == 1 -> "This transaction"
    else -> "${transactionIds.size} transactions"
}

private fun shareFile(context: Context, file: File, format: ExportFormat) {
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
