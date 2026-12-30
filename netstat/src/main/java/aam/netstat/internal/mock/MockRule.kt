package aam.netstat.internal.mock

import aam.netstat.internal.data.ConnectionAddress
import aam.netstat.internal.ui.detail.HttpCodeExplanations
import androidx.annotation.RestrictTo
import com.squareup.moshi.JsonClass
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * What to do with the calls that match: answer them ([code]), fail them ([failure]), or, with
 * neither, let them through to the server. Each after [delayMs].
 *
 * [host] and [path] may hold `*`, any run of characters. A null condition matches everything.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@JsonClass(generateAdapter = true)
public data class MockRule(
    public val id: String,
    public val host: String,
    public val enabled: Boolean = true,
    public val method: String? = null,
    public val path: String? = null,
    /** A GraphQL operation name: on one endpoint nothing else tells two calls apart. */
    public val operation: String? = null,
    public val delayMs: Long = 0,
    /** The id of a [MockFailure]; a string, so that a file from another build still reads. */
    public val failure: String? = null,
    public val code: Int? = null,
    public val headers: Map<String, List<String>> = emptyMap(),
    public val body: String = "",
) {
    public val reason: String get() = code?.let(HttpCodeExplanations::reasonPhrase).orEmpty()

    /** The exception a client would have thrown, or null when this rule does not fail the call. */
    public fun exception(host: String): IOException? = when (MockFailure.of(failure)) {
        MockFailure.NoNetwork ->
            UnknownHostException("Unable to resolve host \"$host\": No address associated with hostname")
        MockFailure.Timeout -> SocketTimeoutException("timeout")
        MockFailure.Dropped -> SocketException("Connection reset")
        null -> null
    }

    /** [operationName] is asked for only when everything else fits: it means reading the body. */
    internal fun matches(method: String, address: ConnectionAddress, operationName: () -> String?): Boolean =
        enabled &&
            (this.method == null || this.method.equals(method, ignoreCase = true)) &&
            glob(host, address.host, ignoreCase = true) &&
            (path == null || glob(path, address.path)) &&
            (operation == null || operation == operationName())
}

internal enum class MockFailure(val id: String, val label: String) {
    NoNetwork("no_network", "No network"),
    Timeout("timeout", "Timeout"),
    Dropped("dropped", "Connection reset"),
    ;

    companion object {
        fun of(id: String?): MockFailure? = entries.firstOrNull { it.id == id }

        /**
         * The failure that repeats a captured exception, by its class name; null when none does. The
         * ways a connection goes away under a call (reset, closed early, an HTTP/2 stream reset) count
         * as one, though an app that catches one of those classes by name can tell them apart.
         */
        fun like(errorType: String?): MockFailure? = when (errorType) {
            "UnknownHostException" -> NoNetwork
            "SocketTimeoutException", "InterruptedIOException" -> Timeout
            "SocketException", "EOFException", "StreamResetException", "ConnectionShutdownException" -> Dropped
            else -> null
        }
    }
}

/** The master switch and the rules, in the order they are tried. What the file holds. */
@JsonClass(generateAdapter = true)
internal data class MockState(val active: Boolean = true, val rules: List<MockRule> = emptyList()) {
    /** How many rules can change a call right now. */
    val inForce: Int get() = if (active) rules.count { it.enabled } else 0
}

private fun glob(pattern: String, text: String, ignoreCase: Boolean = false): Boolean {
    if ('*' !in pattern) return pattern.equals(text, ignoreCase)
    // By hand, not as a regex: several `*` in one backtrack, and this runs inside the app's call.
    val parts = pattern.split('*')
    if (!text.startsWith(parts.first(), ignoreCase)) return false
    var at = parts.first().length
    for (part in parts.subList(1, parts.lastIndex)) {
        val found = text.indexOf(part, at, ignoreCase)
        if (found < 0) return false
        at = found + part.length
    }
    return text.length - at >= parts.last().length && text.endsWith(parts.last(), ignoreCase)
}
