package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
internal fun BodyViewer(
    bodyRef: String?,
    getBodyFile: (String) -> File?,
    modifier: Modifier = Modifier,
) {
    if (bodyRef == null) {
        Text(
            text = "No body",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(16.dp),
        )
        return
    }

    val content = remember(bodyRef) {
        val file = getBodyFile(bodyRef) ?: return@remember "(Body file not found)"
        val size = file.length()
        if (size > 100_000) {
            val preview = file.inputStream().bufferedReader().use { reader ->
                val buf = CharArray(100_000)
                val read = reader.read(buf)
                String(buf, 0, read)
            }
            "$preview\n\n--- Body truncated (${formatFileSize(size)} total) ---"
        } else {
            file.readText()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        SelectionContainer {
            Text(
                text = content,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = CodeFontFamily,
            )
        }
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "%.1fKB".format(bytes / 1024.0)
    else -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
}
