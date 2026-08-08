package aam.netstat.internal.ui.common

/**
 * Small, data-backed formatting helpers shared across the detail/body/TLS screens.
 * None of these synthesize data — they format values already captured (or derive the standard
 * HTTP reason phrase for a status code, which is defined by the spec, not the server).
 */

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
