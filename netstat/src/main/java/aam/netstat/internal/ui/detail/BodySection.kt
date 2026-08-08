package aam.netstat.internal.ui.detail

import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.detail.json.JsonViewer
import aam.netstat.internal.ui.detail.renderers.HexRenderer
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.io.File

private const val SIZE_THRESHOLD = 1_500_000L // ~1.5MB

/** The three body views offered by the segmented control (design 1e/1f). */
internal enum class BodyViewMode { JSON, RAW, HEX }

/**
 * The body card's code area. Renders one of the three [BodyViewMode]s:
 * JSON (pretty tree), Raw (plain text) or Hex. The search/wrap/match state is hoisted
 * to [BodyDetailScreen] (which owns the toggle + bottom search bar).
 */
@Composable
internal fun BodySection(
    bodyRef: String?,
    contentType: String?,
    bodySize: Long,
    getBodyFile: (String) -> File?,
    getBodyBytes: (String) -> ByteArray?,
    viewMode: BodyViewMode,
    wrapLines: Boolean,
    searchQuery: String,
    currentMatchIndex: Int,
    onMatchesChanged: (Int) -> Unit,
    onSelectPath: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (bodyRef == null) {
        Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
            Text(
                text = "No body",
                color = NetstatColors.TextMuted,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }

    val renderParams = RenderParams(
        lineBreak = wrapLines,
        searchQuery = searchQuery.ifEmpty { null },
    )

    val file = remember(bodyRef) { getBodyFile(bodyRef) }

    // Renderers operate on in-memory bytes; large bodies fall through to the
    // virtualized (file-backed) viewer regardless of the selected view.
    val bytes = remember(bodyRef) {
        if (bodySize <= SIZE_THRESHOLD) getBodyBytes(bodyRef) else null
    }

    val useJson = viewMode == BodyViewMode.JSON && bytes != null
    val useHex = viewMode == BodyViewMode.HEX && bytes != null

    // Hex has no search wiring — reset the counter so the bottom bar reads 0/0.
    LaunchedEffect(useHex) { if (useHex) onMatchesChanged(0) }

    when {
        useJson -> JsonViewer(
            body = bytes!!,
            params = renderParams,
            modifier = modifier,
            currentMatchIndex = currentMatchIndex,
            onMatchesChanged = onMatchesChanged,
            onLineSelected = onSelectPath,
        )
        useHex -> {
            Column(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
                HexRenderer().Render(body = bytes!!, params = renderParams, modifier = Modifier.fillMaxSize())
            }
        }
        file != null -> VirtualizedBodyViewer(
            file = file,
            params = renderParams,
            modifier = modifier,
            currentMatchIndex = currentMatchIndex,
            onMatchesChanged = { count ->
                onMatchesChanged(count)
            },
        )
        else -> Box(modifier = modifier.fillMaxSize().background(NetstatColors.Screen)) {
            Text("Body file not found", color = NetstatColors.TextMuted, modifier = Modifier.padding(16.dp))
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 200)
@Composable
private fun BodySectionNoBodyPreview() {
    NetstatTheme {
        BodySection(
            bodyRef = null,
            contentType = null,
            bodySize = 0L,
            getBodyFile = { null },
            getBodyBytes = { null },
            viewMode = BodyViewMode.RAW,
            wrapLines = false,
            searchQuery = "",
            currentMatchIndex = 0,
            onMatchesChanged = {},
            onSelectPath = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 300)
@Composable
private fun BodySectionHexPreview() {
    NetstatTheme {
        BodySection(
            bodyRef = "preview_ref",
            contentType = "application/octet-stream",
            bodySize = 40L,
            getBodyFile = { null },
            getBodyBytes = { "Hello Netstat! Binary body preview bytes".toByteArray() },
            viewMode = BodyViewMode.HEX,
            wrapLines = false,
            searchQuery = "",
            currentMatchIndex = 0,
            onMatchesChanged = {},
            onSelectPath = {},
        )
    }
}
