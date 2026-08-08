package aam.netstat.internal.ui.export

import aam.netstat.internal.NetstatDelegateImpl
import aam.netstat.internal.export.CurlExporter
import aam.netstat.internal.export.ExportFormat
import aam.netstat.internal.export.HarExporter
import aam.netstat.internal.export.JsonExporter
import aam.netstat.internal.export.PlainTextExporter
import aam.netstat.internal.export.PostmanExporter
import aam.netstat.internal.ui.list.FilterState
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.buffer
import okio.sink
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportSheet(
    transactionIds: List<Long>? = null,
    filterState: FilterState? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFormat by remember { mutableStateOf(ExportFormat.CURL) }
    var isExporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Export", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            ExportFormat.entries.forEach { format ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selectedFormat == format,
                            onClick = { selectedFormat = format },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selectedFormat == format, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(format.displayName)
                }
            }

            Spacer(Modifier.height(16.dp))

            if (isExporting) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            } else {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            isExporting = true
                            scope.launch {
                                val text = doExport(transactionIds, filterState, selectedFormat)
                                clipboardManager.setText(AnnotatedString(text))
                                isExporting = false
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Copy") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            isExporting = true
                            scope.launch {
                                val text = doExport(transactionIds, filterState, selectedFormat)
                                shareText(context, text, selectedFormat)
                                isExporting = false
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Share") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private suspend fun doExport(
    transactionIds: List<Long>?,
    filterState: FilterState?,
    format: ExportFormat,
): String = withContext(Dispatchers.IO) {
    val repo = NetstatDelegateImpl.component.repository()
    val ids = transactionIds
        ?: filterState?.let { repo.getFilteredTransactionIds(it) }
        ?: repo.getAllTransactionIds()
    val details = repo.getTransactionDetails(ids)
    val bodyResolver: (String) -> ByteArray? = { ref -> repo.getBodyBytes(ref) }

    when (format) {
        ExportFormat.HAR -> HarExporter.export(details, bodyResolver)
        ExportFormat.CURL -> CurlExporter.export(details, bodyResolver)
        ExportFormat.POSTMAN -> PostmanExporter.export(details, bodyResolver)
        ExportFormat.PLAIN_TEXT -> PlainTextExporter.export(details, bodyResolver)
        ExportFormat.JSON -> JsonExporter.export(details, bodyResolver)
    }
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
