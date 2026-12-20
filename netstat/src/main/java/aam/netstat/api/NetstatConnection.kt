package aam.netstat.api

/**
 * One long-lived connection your app reports to Netstat: an MQTT session, a raw TCP protocol, a
 * socket library Netstat has no adapter for. Get one from [Netstat.openConnection]; it appears in
 * the inspector straight away, as connecting, and every message you report lands in the timeline
 * beside your HTTP traffic.
 *
 * ```kotlin
 * val conn = Netstat.openConnection("mqtt://broker.example.com:1883", protocol = "mqtt")
 * conn.opened()
 * conn.sent(packet, label = "PUBLISH", name = "sensors/temp")
 * conn.received(ack, label = "PUBACK")
 * conn.closed(reason = "disconnect")          // or conn.failed(exception)
 * ```
 *
 * **[label] and [name].** A message's `label` says what kind of message it is (`PUBLISH`,
 * `SUBACK`); its `name` says what it is about (a topic, an operation). Both are optional. The
 * inspector filters and mutes by either — "hide every PINGRESP", "hide sensors/temp" — and
 * searches by name, even when the payload itself is binary.
 *
 * **Contract.**
 * - Every method is thread-safe, returns at once, and never throws into your app.
 * - Messages are stored in the order the calls were made; payload bytes are copied before the call
 *   returns, so you may reuse your buffer. A payload over `NetstatConfig.maxBodySize` is cut there.
 * - The first [closed] or [failed] ends the connection; calls after it are ignored.
 * - A connection opened before [Netstat.init], or while capture is paused, records nothing — every
 *   call is accepted and ignored. Opening one is cheap enough to do unconditionally.
 * - If messages arrive faster than they can be stored, some are dropped rather than held in memory
 *   without bound; the connection's screen says how many. Open, close and failure are never dropped.
 *
 * This class is not meant to be subclassed or constructed; new capabilities arrive as new
 * overloads, so code written against it keeps compiling.
 */
public class NetstatConnection internal constructor(private val sink: ConnectionSink?) {

    /**
     * The connection is established. [statusCode] and [responseHeaders] are whatever the protocol's
     * handshake answered with, if it has one (an MQTT CONNACK return code, say); both are optional.
     */
    @JvmOverloads
    public fun opened(statusCode: Int? = null, responseHeaders: Map<String, List<String>> = emptyMap()) {
        guard { it.opened(statusCode, responseHeaders) }
    }

    /** A text message the app sent. */
    @JvmOverloads
    public fun sent(text: String, label: String? = null, name: String? = null) {
        guard { it.message(sent = true, text = text, bytes = null, label = label, name = name) }
    }

    /** A binary message the app sent. The bytes are copied before this returns. */
    @JvmOverloads
    public fun sent(bytes: ByteArray, label: String? = null, name: String? = null) {
        guard { it.message(sent = true, text = null, bytes = bytes, label = label, name = name) }
    }

    /** A text message the app received. */
    @JvmOverloads
    public fun received(text: String, label: String? = null, name: String? = null) {
        guard { it.message(sent = false, text = text, bytes = null, label = label, name = name) }
    }

    /** A binary message the app received. The bytes are copied before this returns. */
    @JvmOverloads
    public fun received(bytes: ByteArray, label: String? = null, name: String? = null) {
        guard { it.message(sent = false, text = null, bytes = bytes, label = label, name = name) }
    }

    /** The connection ended normally — with the protocol's close [code] and [reason], if it has them. */
    @JvmOverloads
    public fun closed(code: Int? = null, reason: String? = null) {
        guard { it.closed(code, reason) }
    }

    /** The connection failed. The error's class and message are shown on its screen. */
    public fun failed(error: Throwable) {
        guard { it.failed(error) }
    }

    /**
     * Whether this connection was recorded when it was opened — false when it was opened before init
     * or while paused. Fixed at that moment: it stays true after [closed], or once Clear all has
     * removed the row and later calls are dropped.
     */
    public val isRecording: Boolean get() = sink != null

    private inline fun guard(block: (ConnectionSink) -> Unit) {
        val sink = sink ?: return
        // The recorder does not throw by design; this is the API's promise kept even if it did.
        try {
            block(sink)
        } catch (_: Exception) {
        }
    }
}

/** What [NetstatConnection] reports to — implemented by the internal module. */
internal interface ConnectionSink {
    fun opened(statusCode: Int?, responseHeaders: Map<String, List<String>>)
    fun message(sent: Boolean, text: String?, bytes: ByteArray?, label: String?, name: String?)
    fun closed(code: Int?, reason: String?)
    fun failed(error: Throwable)
}
