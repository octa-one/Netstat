package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

internal val SearchHighlightColor = NetstatColors.SearchHighlight
private val HighlightStyle = SpanStyle(background = SearchHighlightColor)

/**
 * Char ranges of [text] matched by [query] under [options] — the in-memory counterpart of
 * [regexMatches] / `FileTextSearcher`, used by the viewers that already hold their text
 * (JSON tree, XML, form data). Matches are non-overlapping and ascending.
 */
internal fun searchRanges(
    text: String,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
): List<IntRange> {
    if (query.isNullOrEmpty() || text.isEmpty()) return emptyList()
    if (options.regex) {
        val pattern = options.compile(query) ?: return emptyList()
        return pattern.findAll(text).mapNotNull { if (it.value.isEmpty()) null else it.range }.toList()
    }
    val ranges = mutableListOf<IntRange>()
    var start = 0
    while (start <= text.length - query.length) {
        val at = text.indexOf(query, start, ignoreCase = !options.caseSensitive)
        if (at < 0) break
        ranges += at until (at + query.length)
        start = at + query.length
    }
    return ranges
}

/** Number of occurrences of [query] in [text] — the "3/17" counter counts hits, not lines. */
internal fun searchCount(text: String, query: String?, options: BodySearchOptions = BodySearchOptions()): Int =
    searchRanges(text, query, options).size

internal fun highlightSearch(
    text: String,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
): AnnotatedString {
    val ranges = searchRanges(text, query, options)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(HighlightStyle, it.first, it.last + 1) }
    }
}

internal fun highlightSearch(
    text: AnnotatedString,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
): AnnotatedString {
    val ranges = searchRanges(text.text, query, options)
    if (ranges.isEmpty()) return text
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(HighlightStyle, it.first, it.last + 1) }
    }
}
