package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

internal val SearchHighlightColor = NetstatColors.SearchHighlight
private val HighlightStyle = SpanStyle(background = SearchHighlightColor)

internal fun highlightSearch(text: String, query: String?): AnnotatedString {
    if (query.isNullOrBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        addHighlightSpans(text, query)
    }
}

internal fun highlightSearch(text: AnnotatedString, query: String?): AnnotatedString {
    if (query.isNullOrBlank()) return text
    return buildAnnotatedString {
        append(text)
        addHighlightSpans(text.text, query)
    }
}

private fun AnnotatedString.Builder.addHighlightSpans(text: String, query: String) {
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase()
    var start = 0
    while (true) {
        val index = lowerText.indexOf(lowerQuery, start)
        if (index < 0) break
        addStyle(HighlightStyle, index, index + query.length)
        start = index + query.length
    }
}
