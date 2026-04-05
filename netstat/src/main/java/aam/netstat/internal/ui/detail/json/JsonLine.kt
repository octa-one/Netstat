package aam.netstat.internal.ui.detail.json

import androidx.compose.ui.text.AnnotatedString

internal data class JsonLine(
    val depth: Int,
    val text: AnnotatedString,
    val path: String,
    val nodeId: String,
    val isCollapsible: Boolean,
    val childCount: Int?,
    val isClosingBrace: Boolean = false,
)
