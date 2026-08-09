package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.NetstatEmptyHint
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val SETUP_SNIPPET_TEXT =
    "Netstat.init(this) {\n" +
        "    redactHeaders(\"Authorization\")\n" +
        "    retention(ONE_DAY)\n" +
        "}\n" +
        "// then, in your OkHttp setup\n" +
        ".addInterceptor(NetstatOkHttp.interceptor())"

/** Empty state / setup guide shown when no transactions have been captured (design 1i). */
@Composable
internal fun NetstatEmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier.size(96.dp).clip(CircleShape).background(NetstatColors.SurfaceHover),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Public,
                        contentDescription = null,
                        tint = Color(0xFF8A90A0),
                        modifier = Modifier.size(46.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "No network activity yet",
                    style = NetstatType.Wordmark.copy(fontSize = 20.sp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "Transactions appear here as your app makes requests. Add the interceptor to start capturing.",
                    style = NetstatType.Hint.copy(color = NetstatColors.TextTertiary, lineHeight = 21.sp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.widthIn(max = 250.dp),
                )
            }

            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SetupSnippet()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = NetstatColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "A silent notification lets you reopen Netstat anytime.",
                        style = NetstatType.Body.copy(fontSize = 12.5.sp, color = NetstatColors.TextTertiary),
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupSnippet() {
    val ident = Color(0xFF82AAFF)
    val str = Color(0xFFC3E88D)
    val enum = Color(0xFFF78C6C)
    val comment = Color(0xFF5B6478)
    val base = Color(0xFFC9D1E0)
    val copy = rememberCopyAction()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0F1420)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 3.dp, top = 3.dp, bottom = 3.dp)
                .heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Get started", fontSize = 12.sp, color = Color(0xFFC9D1E0), modifier = Modifier.weight(1f))
            CopyIconButton(
                contentDescription = "Copy snippet",
                onClick = { copy(SETUP_SNIPPET_TEXT, "Snippet copied") },
                tint = Color(0xFF8A90A0),
                iconSize = 17.dp,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF232A3A)))
        val code = buildAnnotatedString {
            withStyle(SpanStyle(color = ident)) { append("Netstat") }
            withStyle(SpanStyle(color = base)) { append(".") }
            withStyle(SpanStyle(color = ident)) { append("init") }
            withStyle(SpanStyle(color = base)) { append("(this) {\n    ") }
            withStyle(SpanStyle(color = ident)) { append("redactHeaders") }
            withStyle(SpanStyle(color = base)) { append("(") }
            withStyle(SpanStyle(color = str)) { append("\"Authorization\"") }
            withStyle(SpanStyle(color = base)) { append(")\n    ") }
            withStyle(SpanStyle(color = ident)) { append("retention") }
            withStyle(SpanStyle(color = base)) { append("(") }
            withStyle(SpanStyle(color = enum)) { append("ONE_DAY") }
            withStyle(SpanStyle(color = base)) { append(")\n}\n") }
            withStyle(SpanStyle(color = comment)) { append("// then, in your OkHttp setup\n") }
            withStyle(SpanStyle(color = base)) { append(".") }
            withStyle(SpanStyle(color = ident)) { append("addInterceptor") }
            withStyle(SpanStyle(color = base)) { append("(") }
            withStyle(SpanStyle(color = ident)) { append("NetstatOkHttp") }
            withStyle(SpanStyle(color = base)) { append(".") }
            withStyle(SpanStyle(color = ident)) { append("interceptor") }
            withStyle(SpanStyle(color = base)) { append("())") }
        }
        Text(
            code,
            fontFamily = MonoFamily,
            fontSize = 12.sp,
            lineHeight = 22.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

/**
 * The empty results states of 2v (search found nothing) and 2w (filters match nothing): the
 * shared [NetstatEmptyHint] tile with an icon that distinguishes the two cases, copy that names
 * what is actually being searched / filtered, and a tonal reset CTA.
 */
@Composable
internal fun NetstatNoResults(
    query: String?,
    filterState: FilterState,
    onClearSearch: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
    /** Bodies that were never indexed because of their size — see `maxSearchableBodySize`. */
    omittedBodies: Int = 0,
) {
    val searching = !query.isNullOrBlank()
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (searching) {
            NetstatEmptyHint(
                icon = Icons.Default.Search,
                title = "No matches for “$query”",
                // A large body is searched from its own screen, not from here — so "no matches"
                // has to say what was outside the search rather than implying it looked everywhere.
                body = buildString {
                    append("Search covers URLs, headers and bodies small enough to be worth ")
                    append("searching. ")
                    if (omittedBodies > 0) {
                        append(
                            if (omittedBodies == 1) "1 body was too large" else "$omittedBodies bodies were too large",
                        )
                        append(" — open one and search inside it. ")
                    }
                    append("Otherwise try a shorter term or clear the active filters.")
                },
                ctaLabel = if (filterState.copy(searchQuery = null).isDefault()) "Clear search" else "Clear filters",
                onCta = {
                    onClearSearch()
                    if (!filterState.copy(searchQuery = null).isDefault()) onClearFilters()
                },
            )
        } else {
            NetstatEmptyHint(
                icon = Icons.Default.FilterAlt,
                title = "No transactions match",
                body = noFilterMatchExplanation(filterState),
                ctaLabel = "Clear all filters",
                onCta = onClearFilters,
            )
        }
    }
}

/** "No DELETE call returned a 5xx in this session. Remove a filter to widen the results." (2w) */
private fun noFilterMatchExplanation(filter: FilterState): String {
    val subject = filter.method?.let { "No $it call" } ?: "No call"
    val outcome = when {
        filter.statusBuckets.isNotEmpty() -> " returned a ${filter.statusBuckets.sorted().joinToString(" or ")}"
        filter.statusCodeRange != null -> " returned ${filter.statusCodeRange.first}–${filter.statusCodeRange.last}"
        filter.hasError == true -> " failed"
        else -> " matches these filters"
    }
    val scope = filter.host?.let { " on $it" }.orEmpty()
    return "$subject$outcome$scope in this session. Remove a filter to widen the results."
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 700)
@Composable
private fun NetstatEmptyStatePreview() {
    NetstatTheme { NetstatEmptyState() }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun NetstatNoSearchMatchesPreview() {
    NetstatTheme {
        NetstatNoResults(
            query = "payment_intent",
            filterState = FilterState(searchQuery = "payment_intent"),
            onClearSearch = {},
            onClearFilters = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 420)
@Composable
private fun NetstatNoFilterMatchesPreview() {
    NetstatTheme {
        NetstatNoResults(
            query = null,
            filterState = FilterState(method = "DELETE", statusBuckets = setOf("5xx")),
            onClearSearch = {},
            onClearFilters = {},
        )
    }
}
