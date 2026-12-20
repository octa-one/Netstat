package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Line-number gutter metrics shared by every code view (JSON, raw, XML per design 2e). */
internal val CodeGutterWidth: Dp = 34.dp
internal val CodeGutterGap: Dp = 12.dp

/** The air above the first and below the last code line. */
internal val CodeSurfaceInset: Dp = 10.dp

/**
 * The #FBFBFE code surface with a 1px top divider and [CodeSurfaceInset] above and below
 * [content] (design 1e/1f) — the frame every body renderer sits in.
 *
 * Content that [scrolls] puts that inset inside its own scroll instead: padded from out here, its
 * lines are cut off in the blank strip under the divider rather than at the divider.
 */
@Composable
internal fun CodeSurface(modifier: Modifier = Modifier, scrolls: Boolean = false, content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.CodeSurface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Box(Modifier.fillMaxSize().padding(vertical = if (scrolls) 0.dp else CodeSurfaceInset)) {
            content()
        }
    }
}

/** A body still being decoded. The spinner waits: most are ready before it would be seen. */
@Composable
internal fun BodyLoading(modifier: Modifier = Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPINNER_DELAY_MS)
        slow = true
    }
    CodeSurface(modifier) {
        if (slow) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

private const val SPINNER_DELAY_MS = 300L

/** The most of one line or value a row lays out; past it the text is cut, and Raw has the rest. */
private const val MAX_ROW_CHARS = 10_000

/** A single value can be the whole body, and one [Text] of that size stops the screen for seconds. */
internal fun String.clipped(): String = if (length <= MAX_ROW_CHARS) this else take(MAX_ROW_CHARS) + "…"

/**
 * A body with no file behind it, as text: a message small enough to be kept in its row. Anything
 * larger has a file and goes to [VirtualizedBodyViewer] — one [Text] of 500 KB takes seconds.
 */
@Composable
internal fun PlainTextBody(body: ByteArray, state: BodyViewState, modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val text = remember(body) { String(body, Charsets.UTF_8) }
    val hitTint = NetstatColors.SearchHighlight
    val query = state.activeQuery
    val options = state.options
    LaunchedEffect(text, query, options) { state.reportMatches(searchCount(text, query, options)) }
    CodeSurface(modifier, scrolls = true) {
        SelectionContainer {
            Text(
                text = remember(text, query, options, hitTint) { highlightSearch(text, query, options, hitTint) },
                style = NetstatType.Code,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(top = CodeSurfaceInset, bottom = CodeSurfaceInset + bottomInset),
            )
        }
    }
}

/**
 * One code line: the fixed 34dp end-aligned line-number gutter (selection-disabled), then [content]. Row tints / click
 * handling go on [modifier].
 */
@Composable
internal fun CodeRow(gutter: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().then(modifier)) {
        DisableSelection {
            Text(
                text = gutter,
                style = NetstatType.LineNumber,
                textAlign = TextAlign.End,
                modifier = Modifier.width(CodeGutterWidth).padding(end = CodeGutterGap),
            )
        }
        content()
    }
}
