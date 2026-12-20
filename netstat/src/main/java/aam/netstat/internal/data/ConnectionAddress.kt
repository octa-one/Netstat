package aam.netstat.internal.data

import java.net.URI

/**
 * Where a connection goes, as the row stores it: scheme, host and path. Host + path is also the
 * key a mute is stored under ([aam.netstat.internal.ui.list.connectionKey]).
 *
 * A connection URL is the caller's own string, not one a client library has already validated, so
 * this never throws. A URL without `scheme://host` — `broker:1883`, which [URI] reads as the
 * scheme "broker" with no host — is kept whole as the host. Splitting it some other way would give
 * every such connection an empty host, and one mute would hide them all.
 */
internal class ConnectionAddress(val scheme: String, val host: String, val path: String) {
    internal companion object {
        fun parse(url: String): ConnectionAddress =
            split(url) ?: ConnectionAddress(scheme = "", host = url, path = "")

        /**
         * The same for an HTTP exchange, whose URL OkHttp or a host has accepted: with nothing to
         * tell scheme and host apart, what is there is shown as the path.
         */
        fun ofRequest(url: String): ConnectionAddress =
            split(url) ?: ConnectionAddress(scheme = "", host = "", path = url.substringBefore('?').substringBefore('#'))

        /**
         * Null without `scheme://host`. By hand rather than with [URI] alone, which refuses URLs that
         * are sent every day (a raw `|` or `{` in the query) and finds no host in `my_host`. [URI]
         * is still what decodes the path, whenever it can read it.
         */
        private fun split(url: String): ConnectionAddress? {
            val match = ADDRESS.find(url) ?: return null
            val (scheme, authority, rawPath) = match.destructured
            val hostPort = authority.substringAfterLast('@')
            val host = if (hostPort.startsWith("[")) {
                hostPort.substringBefore(']') + "]"
            } else {
                hostPort.substringBefore(':')
            }
            if (host.isEmpty()) return null
            val path = runCatching { URI("x://h$rawPath").path }.getOrNull() ?: rawPath
            return ConnectionAddress(scheme, host, path)
        }

        private val ADDRESS = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://([^/?#]*)([^?#]*)")
    }
}
