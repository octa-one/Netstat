package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.common.httpReasonPhrase
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design 2x — the body card's empty state: a hairline under the card header, then a centered
 * column on the screen surface with a 30dp file glyph, the title and one line explaining why
 * there is nothing to render. [message] is derived from what was actually captured
 * (see [emptyBodyMessage]); it is never a guess.
 */
@Composable
internal fun EmptyBodyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
) {
    Column(modifier.fillMaxSize().background(NetstatColors.CodeSurface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Icon(
                Icons.Outlined.InsertDriveFile,
                contentDescription = null,
                tint = NetstatColors.TextFaint,
                modifier = Modifier.size(30.dp),
            )
            Text(title, style = NetstatType.ScreenTitle, textAlign = TextAlign.Center)
            if (!message.isNullOrBlank()) {
                Text(
                    message,
                    style = NetstatType.Body.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = NetstatColors.TextMuted,
                    ),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * What every view shows when it can make nothing of the body: `Can't show as Image`. One screen, so
 * that a damaged image and a body forced into the wrong view read as the same kind of thing.
 */
@Composable
internal fun UnreadableBodyState(viewLabel: String, modifier: Modifier = Modifier) {
    EmptyBodyState(
        title = "Can't show as $viewLabel",
        modifier = modifier,
        message = "The body is damaged or in another format. Raw and Hex show it as it was captured.",
    )
}

/**
 * "No request body" / "No response body" — the 2x title. [unread]: the app closed the response
 * without reading any of it, so the absence says nothing about what the server sent.
 */
internal fun emptyBodyTitle(isRequest: Boolean, unread: Boolean = false): String = when {
    isRequest -> "No request body"
    unread -> "Body not read by the app"
    else -> "No response body"
}

/**
 * The 2x explanation line, built from the stored response only: "The server returned 204 with
 * content-length 0. Nothing to render." Falls back to the shorter forms when the status code or
 * `Content-Length` was not captured.
 */
internal fun emptyBodyMessage(
    isRequest: Boolean,
    statusCode: Int? = null,
    contentLength: String? = null,
    unread: Boolean = false,
): String {
    if (isRequest) return "This request was sent without a body. Nothing to render."
    if (unread) {
        val announced = contentLength?.let { " The server announced $it bytes." }.orEmpty()
        return "The app closed this response without reading it, and Netstat only keeps what " +
            "the app reads.$announced"
    }
    if (statusCode == null) return "No response body was captured. Nothing to render."
    val length = contentLength?.let { " with content-length $it" }.orEmpty()
    return "The server returned $statusCode$length. Nothing to render."
}

/** The header chip 2x shows in place of the content type: "204 No Content". */
internal fun emptyBodyStatusLabel(statusCode: Int?): String? {
    if (statusCode == null) return null
    val reason = httpReasonPhrase(statusCode)
    return if (reason.isEmpty()) statusCode.toString() else "$statusCode $reason"
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 320)
@Composable
private fun EmptyBodyStatePreview() {
    NetstatTheme {
        EmptyBodyState(
            title = emptyBodyTitle(isRequest = false),
            message = emptyBodyMessage(isRequest = false, statusCode = 204, contentLength = "0"),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 320)
@Composable
private fun EmptyRequestBodyStatePreview() {
    NetstatTheme {
        EmptyBodyState(
            title = emptyBodyTitle(isRequest = true),
            message = emptyBodyMessage(isRequest = true),
        )
    }
}
