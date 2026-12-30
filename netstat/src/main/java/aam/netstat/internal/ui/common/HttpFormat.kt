package aam.netstat.internal.ui.common

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Small, data-backed formatting helpers shared across the detail/body/TLS screens.
 * None of these synthesize data — they format values already captured (or derive the standard
 * HTTP reason phrase for a status code, which is defined by the spec, not the server).
 */

/** "142ms" / "1.2s" / "2m 5s" — durations across list and detail screens. */
internal fun formatDuration(ms: Long): String = when {
    // Spaced, as everywhere else a number meets its unit ("24.3 KB", the timing card's "142 ms").
    ms < 1000 -> "${ms} ms"
    ms < 60_000 -> "%.1f s".format(Locale.ROOT, ms / 1000.0)
    else -> "%dm %02ds".format(Locale.ROOT, ms / 60_000, (ms % 60_000) / 1000)
}

/**
 * Coarse elapsed time for something still running — "34s", "12m", "2h".
 * A live row repaints every second, so it drops the sub-unit that would flicker with it.
 */
internal fun formatElapsed(ms: Long): String {
    val seconds = ms / 1000
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m"
        else -> "${seconds / 3600}h"
    }
}

/** "512 B" / "1.2 KB" / "3.4 MB" — sizes across list and detail screens. */
internal fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(Locale.ROOT, bytes / 1024.0)
    else -> "%.1f MB".format(Locale.ROOT, bytes / (1024.0 * 1024.0))
}

/** Standard reason phrase for an HTTP status code, e.g. 200 → "OK". Empty for unknown codes. */
internal fun httpReasonPhrase(code: Int): String = when (code) {
    200 -> "OK"
    201 -> "Created"
    202 -> "Accepted"
    204 -> "No Content"
    206 -> "Partial Content"
    301 -> "Moved Permanently"
    302 -> "Found"
    303 -> "See Other"
    304 -> "Not Modified"
    307 -> "Temporary Redirect"
    308 -> "Permanent Redirect"
    400 -> "Bad Request"
    401 -> "Unauthorized"
    403 -> "Forbidden"
    404 -> "Not Found"
    405 -> "Method Not Allowed"
    408 -> "Request Timeout"
    409 -> "Conflict"
    410 -> "Gone"
    422 -> "Unprocessable Entity"
    429 -> "Too Many Requests"
    500 -> "Internal Server Error"
    501 -> "Not Implemented"
    502 -> "Bad Gateway"
    503 -> "Service Unavailable"
    504 -> "Gateway Timeout"
    else -> ""
}

/** Display form of the negotiated HTTP/ALPN protocol: "h2" → "HTTP/2", "http/1.1" → "HTTP/1.1". */
internal fun formatHttpProtocol(protocol: String?): String = when (protocol?.lowercase()) {
    null, "" -> "—"
    "h2", "h2_prior_knowledge" -> "HTTP/2"
    "h3" -> "HTTP/3"
    "http/1.0" -> "HTTP/1.0"
    "http/1.1" -> "HTTP/1.1"
    "quic" -> "QUIC"
    "spdy/3.1" -> "SPDY/3.1"
    else -> protocol.uppercase()
}

/** Display form of a TLS version: "TLSv1.3" → "TLS 1.3". */
internal fun formatTlsVersion(version: String?): String = when {
    version.isNullOrEmpty() -> "—"
    version.startsWith("TLSv", ignoreCase = true) -> "TLS " + version.substring(4)
    version.startsWith("SSLv", ignoreCase = true) -> "SSL " + version.substring(4)
    else -> version
}

/** Compact ALPN label for the TLS screen: "h2" stays "h2", "http/1.1" stays as-is. */
internal fun formatAlpn(protocol: String?): String = when (protocol?.lowercase()) {
    null, "" -> "—"
    else -> protocol.lowercase()
}

/** Wall-clock stamp the connection screens print ("opened 09:37:49"). */
internal val WS_CLOCK: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

internal fun wsClock(epochMs: Long): String = WS_CLOCK.format(Instant.ofEpochMilli(epochMs))

/** "3m 12s" / "45s" — the connection-age form the design uses ("opened 09:37:49 · 3m 12s"). */
internal fun formatConnDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

/** Coarse span for a histogram's axis label — "3m", "45s" (design 2r: "3m ago → now"). */
internal fun formatSpanLabel(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return if (totalSec >= 60) "${(totalSec + 30) / 60}m" else "${totalSec}s"
}
