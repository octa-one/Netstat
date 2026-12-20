package aam.netstat.api

/**
 * Names the messages of a protocol Netstat does not know, as they are stored — set in
 * [NetstatConfig.messageLabelers].
 *
 * A message's **label** is what kind of message it is (`SEND`, `MESSAGE`, `ack`) and its **name**
 * what it is about (a destination, a topic, an event). Both are stored with the message, so the
 * list shows them, search finds them, and a long press hides one kind or one subject from the
 * timeline — the same as the graphql-ws labels Netstat applies itself.
 *
 * This is for traffic Netstat captures on its own: WebSocket frames through
 * `NetstatOkHttp.newWebSocket` or `NetstatOkHttp.webSocketFactory`, where the app never sees the
 * message on its way to storage. A connection reported through [Netstat.openConnection] passes its
 * labels with each call instead; labelers only see the messages that arrived without one.
 *
 * ```
 * Netstat.init(this) {
 *     messageLabelers = listOf(StompLabeler)
 * }
 *
 * object StompLabeler : MessageLabeler {
 *     override fun forConnection(connection: LabeledConnection): ConnectionLabeler? =
 *         if (connection.header("Sec-WebSocket-Protocol")?.contains("stomp") == true) {
 *             ConnectionLabeler { message -> parseStomp(message.text) }
 *         } else {
 *             null
 *         }
 * }
 * ```
 *
 * **Threading.** Both calls run on the connection's writer, never on the app's threads, so a slow
 * labeler delays only the recording — but it delays *all* of that connection's recording, and a
 * writer that falls far enough behind drops messages (counted on the connection's screen). Keep
 * them to a parse of the payload. Connections are written independently, so [forConnection] can run
 * on several threads at once; one [ConnectionLabeler] is called once per message, in order, one
 * call at a time, though not always on the same thread.
 *
 * **Failure.** Nothing a labeler throws reaches the app or loses a message: the message is stored
 * unlabelled, and a labeler that throws is not asked again for that connection.
 */
public interface MessageLabeler {
    /**
     * A labeler for [connection]'s messages, or null to leave this connection alone. Called once,
     * before its first message is stored.
     */
    public fun forConnection(connection: LabeledConnection): ConnectionLabeler?
}

/**
 * Labels the messages of one connection, in order — the place to keep what the protocol carries
 * from one message to the next (a subscription id and its destination).
 */
public fun interface ConnectionLabeler {
    /**
     * The label and name for [message], or null — or a [MessageLabel] with neither set — to leave it
     * to the next labeler.
     */
    public fun label(message: LabeledMessage): MessageLabel?
}

/** A connection, as far as Netstat knows it when its first message is stored. */
public class LabeledConnection internal constructor(
    /** The URL it was opened with: `wss://api.example.com/ws`. */
    public val url: String,
    /** Its protocol id, lower-cased: `websocket` for an OkHttp socket, or what `openConnection` named. */
    public val protocol: String,
    /**
     * The request headers as stored (redacted ones read `**`). For an OkHttp WebSocket these are the
     * headers of the `Request` the socket was opened with, not the handshake OkHttp adds to it, so
     * `Sec-WebSocket-Protocol` is here only when the client put it on that request.
     */
    public val requestHeaders: Map<String, List<String>>,
) {
    /** The first value of header [name], in any case; null when it was not sent. */
    public fun header(name: String): String? =
        requestHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    override fun toString(): String = "LabeledConnection(url=$url, protocol=$protocol)"
}

/** One message, as Netstat is about to store it. */
public class LabeledMessage internal constructor(
    /** True for a message the app sent, false for one it received. */
    public val sent: Boolean,
    /** A text message's payload; null for a binary one. */
    public val text: String?,
    private val data: ByteArray?,
    /** Its size on the wire, in bytes. The payload here can be shorter: see [isTruncated]. */
    public val size: Long,
    /** True when Netstat kept less than the whole message (it is cut at `maxBodySize`). */
    public val isTruncated: Boolean,
) {
    /** A binary message's payload — a copy, so changing it changes nothing stored; null for text. */
    public val bytes: ByteArray? by lazy(LazyThreadSafetyMode.NONE) { data?.copyOf() }

    override fun toString(): String = "LabeledMessage(sent=$sent, size=$size)"
}

/**
 * What a [ConnectionLabeler] says about a message. Either may be null.
 *
 * Two explicit constructors rather than a default argument: a defaulted parameter compiles callers
 * against a synthetic constructor holding every parameter, so a field added later would break them.
 * A new field gets a new constructor.
 */
public class MessageLabel(
    /** What kind of message it is — `SEND`, `ack`. */
    public val label: String?,
    /** What it is about — a destination, a topic, an event name. */
    public val name: String?,
) {
    /** A label with no name. */
    public constructor(label: String?) : this(label, null)

    override fun toString(): String = "MessageLabel(label=$label, name=$name)"
}
