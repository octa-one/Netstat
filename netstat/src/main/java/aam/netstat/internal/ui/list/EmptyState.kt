package aam.netstat.internal.ui.list

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFEEEDF4)),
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

@Composable
private fun SetupSnippet() {
    val ident = Color(0xFF82AAFF)
    val str = Color(0xFFC3E88D)
    val enum = Color(0xFFF78C6C)
    val comment = Color(0xFF5B6478)
    val base = Color(0xFFC9D1E0)
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0F1420)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Get started", fontSize = 12.sp, color = Color(0xFFC9D1E0), modifier = Modifier.weight(1f))
            Icon(
                Icons.Default.ContentCopy,
                contentDescription = "Copy snippet",
                tint = Color(0xFF8A90A0),
                modifier = Modifier
                    .size(17.dp)
                    .clickable { clipboard.setText(AnnotatedString(SETUP_SNIPPET_TEXT)) },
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
 * Search suggestions strip shown above the bottom bar when search is focused but empty
 * (design 1k): recent free-text searches (clock) and saved filters (magnifier) as pills,
 * with the live list still visible behind.
 */
@Composable
internal fun NetstatSearchSuggestions(
    recents: List<String>,
    presets: List<Pair<String, FilterState>>,
    onPickRecent: (String) -> Unit,
    onApplyPreset: (FilterState) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (recents.isEmpty() && presets.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth().background(NetstatColors.Screen)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            recents.forEach { query ->
                SuggestionPill(
                    icon = { Icon(Icons.Default.Schedule, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(13.dp)) },
                    onClick = { onPickRecent(query) },
                ) {
                    Text(query, style = NetstatType.Body)
                }
            }
            if (recents.isNotEmpty() && presets.isNotEmpty()) {
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .width(1.dp)
                        .height(20.dp)
                        .background(NetstatColors.DividerStrong),
                )
            }
            presets.forEach { (name, filter) ->
                SuggestionPill(
                    icon = { Icon(Icons.Default.Search, contentDescription = null, tint = NetstatColors.TextMuted, modifier = Modifier.size(13.dp)) },
                    onClick = { onApplyPreset(filter) },
                ) {
                    Text(name, style = NetstatType.Value.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium))
                }
            }
        }
    }
}

@Composable
private fun SuggestionPill(
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NetstatColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        label()
    }
}

/** Shown when a search / filter yields no matches. */
@Composable
internal fun NetstatNoResults(query: String?, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = if (!query.isNullOrBlank()) "No results for \"$query\"" else "No transactions match these filters.",
            style = NetstatType.Hint.copy(fontSize = 15.sp, color = NetstatColors.TextTertiary),
            modifier = Modifier.padding(32.dp),
        )
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 700)
@Composable
private fun NetstatEmptyStatePreview() {
    NetstatTheme { NetstatEmptyState() }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatSearchSuggestionsPreview() {
    NetstatTheme {
        NetstatSearchSuggestions(
            recents = listOf("users", "auth", "checkout"),
            presets = listOf(
                "Errors" to FilterState(hasError = true),
                "Slow > 1s" to FilterState(minDuration = 1000L),
            ),
            onPickRecent = {},
            onApplyPreset = {},
        )
    }
}
