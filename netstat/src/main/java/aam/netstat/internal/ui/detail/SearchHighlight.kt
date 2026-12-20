package aam.netstat.internal.ui.detail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Char ranges of [text] matched by [query] under [options] — the in-memory counterpart of
 * [regexMatches] / `FileTextSearcher`, used by the viewers that already hold their text
 * (JSON tree, XML, form data). Matches are non-overlapping and ascending.
 */
internal fun searchRanges(
    text: String,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
): List<IntRange> = if (query.isNullOrEmpty()) emptyList() else rangeFinder(query, options)(text)

/** [searchRanges] for many texts: a regex is compiled once, not for every line. */
internal fun rangeFinder(query: String, options: BodySearchOptions): (String) -> List<IntRange> {
    if (!options.regex) return { text -> plainRanges(text, query, options.caseSensitive) }
    val pattern = options.compile(query) ?: return { emptyList() }
    return { text -> pattern.findAll(text).mapNotNull { if (it.value.isEmpty()) null else it.range }.toList() }
}

private fun plainRanges(text: String, query: String, caseSensitive: Boolean): List<IntRange> {
    if (query.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var start = 0
    while (start <= text.length - query.length) {
        val at = text.indexOf(query, start, ignoreCase = !caseSensitive)
        if (at < 0) break
        ranges += at until (at + query.length)
        start = at + query.length
    }
    return ranges
}

/** Number of occurrences of [query] in [text] — the "3/17" counter counts hits, not lines. */
internal fun searchCount(text: String, query: String?, options: BodySearchOptions = BodySearchOptions()): Int =
    searchRanges(text, query, options).size

/**
 * [text] with every hit tinted. The colour is a parameter rather than a token read here, because
 * the callers wrap this in `remember { }` — a composable getter cannot be reached from inside one,
 * and a top-level `val` holding the token would keep the light theme's yellow in the dark theme.
 */
internal fun highlightSearch(
    text: String,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
    highlight: Color,
): AnnotatedString {
    val ranges = searchRanges(text, query, options)
    if (ranges.isEmpty()) return AnnotatedString(text)
    val style = SpanStyle(background = highlight)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(style, it.first, it.last + 1) }
    }
}

internal fun highlightSearch(
    text: AnnotatedString,
    query: String?,
    options: BodySearchOptions = BodySearchOptions(),
    highlight: Color,
): AnnotatedString {
    val ranges = searchRanges(text.text, query, options)
    if (ranges.isEmpty()) return text
    val style = SpanStyle(background = highlight)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(style, it.first, it.last + 1) }
    }
}
