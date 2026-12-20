package aam.netstat.internal.ui.detail

import aam.netstat.internal.ui.detail.ErrorExplanations.summary
import aam.netstat.internal.ui.detail.ErrorExplanations.tips
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Human-readable guidance for failed transactions (design 1L). Provides a one-line [summary]
 * for the error banner subtitle and an icon-bulleted [tips] list for the "What to check" card.
 * Nothing here is synthesized from the transaction — it is fixed guidance keyed on the
 * exception class name captured in [aam.netstat.internal.data.db.EntryEntity.errorType].
 */
internal object ErrorExplanations {

    /** Which stroke glyph precedes a tip row in the "What to check" list. */
    internal enum class TipIcon { WIFI, GLOBE, LOCK, CLOCK, SERVER }

    /** One "What to check" row: a leading [icon] and a rich sentence with the key term bolded. */
    internal data class Tip(val icon: TipIcon, val text: AnnotatedString)

    /** Short human phrase for the error banner subtitle (never the raw exception class). */
    fun summary(errorType: String?): String = when (errorType) {
        "UnknownHostException" -> "No response received from server"
        "SSLHandshakeException", "SSLPeerUnverifiedException", "SSLException" -> "Secure connection could not be established"
        "SocketTimeoutException", "InterruptedIOException" -> "The connection timed out"
        "ConnectException" -> "Connection refused by the server"
        "NoRouteToHostException" -> "Server network is unreachable"
        "ProtocolException" -> "The server sent an invalid response"
        "EOFException" -> "The connection closed unexpectedly"
        "UnknownServiceException" -> "Cleartext HTTP is not permitted"
        else -> "No response received from server"
    }

    /** Icon-bulleted checklist of likely causes, tailored to the [errorType]. */
    fun tips(errorType: String?): List<Tip> = when (errorType) {
        "UnknownHostException" -> listOf(
            tip(TipIcon.WIFI, "The device may be ", "offline", " or on a captive Wi-Fi portal."),
            tip(TipIcon.GLOBE, "DNS could not resolve the host — check the ", "domain spelling", " and DNS."),
            tip(TipIcon.LOCK, "A ", "VPN or proxy", " may be blocking the connection."),
        )
        "SSLHandshakeException", "SSLPeerUnverifiedException", "SSLException" -> listOf(
            tip(TipIcon.LOCK, "The server's ", "TLS certificate", " may be invalid, expired, or self-signed."),
            tip(TipIcon.CLOCK, "Check the device's ", "date and time", " — a wrong clock breaks validation."),
            tip(TipIcon.GLOBE, "A ", "proxy or firewall", " may be intercepting the TLS handshake."),
        )
        "SocketTimeoutException", "InterruptedIOException" -> listOf(
            tip(TipIcon.WIFI, "The ", "network", " may be slow or unstable."),
            tip(TipIcon.SERVER, "The ", "server", " took too long to respond or is overloaded."),
            tip(TipIcon.CLOCK, "Consider a longer ", "timeout", " for this endpoint."),
        )
        "ConnectException", "NoRouteToHostException" -> listOf(
            tip(TipIcon.SERVER, "The ", "server", " may be down or refusing connections."),
            tip(TipIcon.GLOBE, "Verify the ", "host and port", " are correct and reachable."),
            tip(TipIcon.LOCK, "A ", "firewall or VPN", " may be blocking the route."),
        )
        "ProtocolException", "EOFException" -> listOf(
            tip(TipIcon.SERVER, "The server sent a ", "malformed", " or truncated response."),
            tip(TipIcon.GLOBE, "A ", "proxy", " may be altering the response."),
            tip(TipIcon.WIFI, "The ", "connection", " dropped before the response completed."),
        )
        "UnknownServiceException" -> listOf(
            tip(TipIcon.LOCK, "Cleartext ", "HTTP", " traffic is blocked — the endpoint requires HTTPS."),
            tip(TipIcon.SERVER, "Check the app's ", "network security config", "."),
        )
        else -> listOf(
            tip(TipIcon.GLOBE, "Check the ", "network connection", " and the request URL."),
            tip(TipIcon.SERVER, "The ", "server", " may have failed before sending a response."),
        )
    }

    /**
     * The key term reads a step stronger than the sentence around it. Weight alone, with no
     * colour: the tips are built outside a composition, and a colour baked in here would be one
     * theme's and stay that theme's — [TipRows] sets the sentence colour and this inherits it.
     */
    private val boldTerm = SpanStyle(fontWeight = FontWeight.SemiBold)

    private fun tip(icon: TipIcon, prefix: String, term: String, suffix: String): Tip =
        Tip(icon, buildAnnotatedString {
            append(prefix)
            withStyle(boldTerm) { append(term) }
            append(suffix)
        })
}
