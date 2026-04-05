package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.CodeFontFamily
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun HeadersSection(
    title: String,
    headersJson: String?,
) {
    if (headersJson.isNullOrBlank()) return

    var expanded by remember { mutableStateOf(true) }
    val headers = remember(headersJson) { parseHeaders(headersJson) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                headers.forEach { (name, values) ->
                    Row(modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(
                            text = "$name: ",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = values.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                        )
                    }
                }
            }
        }
    }
}

private fun parseHeaders(json: String): List<Pair<String, List<String>>> {
    return try {
        val obj = JSONObject(json)
        obj.keys().asSequence().map { key ->
            val arr = obj.getJSONArray(key)
            key to (0 until arr.length()).map { arr.getString(it) }
        }.toList()
    } catch (e: Exception) {
        emptyList()
    }
}
