package aam.netstat.internal.ui.detail.cookies

import aam.netstat.internal.di.transactionDetailFactory
import aam.netstat.internal.ui.common.CardRowDivider
import aam.netstat.internal.ui.common.CardSectionHeader
import aam.netstat.internal.ui.common.CopyIconButton
import aam.netstat.internal.ui.common.KeyBadge
import aam.netstat.internal.ui.common.KeyValueRow
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatEmptyHint
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.REDACTION_SENTINEL
import aam.netstat.internal.ui.common.rememberCopyAction
import aam.netstat.internal.ui.common.systemBottomInset
import aam.netstat.internal.ui.detail.TransactionDetailViewModel
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Design 1u — the cookies of one transaction in two cards: what the request sent and what the
 * response set. Values redacted by `redactHeaders` render as the dotted mask.
 */
@Composable
internal fun CookieViewerScreen(
    transactionId: Long,
    onBack: () -> Unit,
    viewModel: TransactionDetailViewModel = viewModel(
        factory = transactionDetailFactory(transactionId),
    ),
) {
    val detail by viewModel.detail.collectAsState(initial = null)
    val sections by viewModel.sections.collectAsState()

    CookieViewerContent(
        requestLine = detail?.request?.let { "${it.method} ${it.path}" },
        sent = sections.sentCookies,
        received = sections.setCookies,
        onBack = onBack,
    )
}

@Composable
private fun CookieViewerContent(
    requestLine: String?,
    sent: List<Pair<String, String>>,
    received: List<ParsedCookie>,
    onBack: () -> Unit,
) {
    val copy = rememberCopyAction()

    val copySent = { copy(sent.joinToString("; ") { (n, v) -> "$n=$v" }, "Cookies copied") }
    val copySet = { copy(received.joinToString("\n", transform = ::setCookieLine), "Cookies copied") }

    NetstatDetailScaffold(
        title = "Cookies",
        subtitle = requestLine,
        onBack = onBack,
        actions = {
            NetstatOverflowAction { dismiss ->
                NetstatMenuItem(
                    text = "Copy sent cookies",
                    icon = Icons.Default.ContentCopy,
                    enabled = sent.isNotEmpty(),
                    onClick = { dismiss(); copySent() },
                )
                NetstatMenuItem(
                    text = "Copy set cookies",
                    enabled = received.isNotEmpty(),
                    onClick = { dismiss(); copySet() },
                )
            }
        },
    ) { innerPadding ->
        if (sent.isEmpty() && received.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                NetstatEmptyHint(
                    icon = Icons.Default.Cookie,
                    title = "No cookies",
                    body = "Neither the request nor the response carried a Cookie or Set-Cookie header.",
                )
            }
            return@NetstatDetailScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + systemBottomInset()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sent.isNotEmpty()) {
                NetstatCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                    CardSectionHeader(
                        title = "Sent with the request",
                        count = sent.size,
                        trailing = { CopyIcon("Copy sent cookies", onClick = copySent) },
                    )
                    sent.forEach { (name, value) ->
                        CardRowDivider()
                        KeyValueRow(name = name, value = value)
                    }
                }
            }

            if (received.isNotEmpty()) {
                NetstatCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                    CardSectionHeader(
                        title = "Set by the response",
                        count = received.size,
                        trailing = { CopyIcon("Copy set cookies", onClick = copySet) },
                    )
                    received.forEach { cookie ->
                        CardRowDivider()
                        KeyValueRow(name = cookie.name, value = cookie.value)
                        val attributes = cookieAttributes(cookie)
                        if (attributes.isNotEmpty()) {
                            CardRowDivider()
                            CookieAttributesRow(attributes)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CopyIcon(description: String, onClick: () -> Unit) {
    CopyIconButton(contentDescription = description, onClick = onClick)
}

/** A `Set-Cookie`'s attributes: the design's own row under the value, label over wrapped chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookieAttributesRow(attributes: List<CookieAttribute>) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("attributes", style = NetstatType.Meta.copy(color = NetstatColors.TextTertiary))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            attributes.forEach { KeyBadge(it.label, tone = if (it.emphasised) RolePalette.Warn else RolePalette.Muted, mono = true) }
        }
    }
}

private class CookieAttribute(val label: String, val emphasised: Boolean)

/** Attribute chips in the design's order; the security flags are the amber ones. */
private fun cookieAttributes(cookie: ParsedCookie): List<CookieAttribute> = buildList {
    cookie.domain?.let { add(CookieAttribute("Domain=$it", false)) }
    cookie.path?.let { add(CookieAttribute("Path=$it", false)) }
    cookie.expires?.let { add(CookieAttribute("Expires=$it", false)) }
    cookie.maxAge?.let { add(CookieAttribute("Max-Age=$it", false)) }
    if (cookie.httpOnly) add(CookieAttribute("HttpOnly", true))
    if (cookie.secure) add(CookieAttribute("Secure", true))
    cookie.sameSite?.let { add(CookieAttribute("SameSite=$it", false)) }
}

/** Rebuilds a `Set-Cookie` line from the parsed parts, for the copy action. */
private fun setCookieLine(cookie: ParsedCookie): String =
    (listOf("${cookie.name}=${cookie.value}") + cookieAttributes(cookie).map { it.label })
        .joinToString("; ")

// --- Previews ---

private object CookiePreview {
    val sent = listOf("sid" to REDACTION_SENTINEL, "locale" to "en-GB")
    val received = listOf(
        ParsedCookie(
            name = "sid",
            value = "s%3AiJ2f0k9",
            domain = ".example.com",
            path = "/",
            expires = "Sat, 15 Aug 2026 09:41 GMT",
            secure = true,
            httpOnly = true,
            sameSite = "Lax",
        ),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 812)
@Composable
private fun CookieViewerPreview() {
    NetstatTheme {
        CookieViewerContent(
            requestLine = "GET /api/v2/feed",
            sent = CookiePreview.sent,
            received = CookiePreview.received,
            onBack = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 500)
@Composable
private fun CookieViewerEmptyPreview() {
    NetstatTheme {
        CookieViewerContent(requestLine = "GET /api/v2/feed", sent = emptyList(), received = emptyList(), onBack = {})
    }
}
