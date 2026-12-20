package aam.netstat.internal.protocol

import aam.netstat.api.ConnectionLabeler
import aam.netstat.api.LabeledMessage
import aam.netstat.api.MessageLabel

/**
 * Netstat's own labeler, for graphql-ws and graphql-transport-ws over a WebSocket: the envelope's
 * `type` is the label, and the operation is the name — read off a `subscribe` / `start`, and
 * remembered by id for the `next` / `complete` frames that only carry the id.
 *
 * It goes through the same interface as a host's labelers and is asked after them. The one thing
 * it has that they do not is [matched]: the recorder then marks the connection as graphql-ws, which
 * the GraphQL filter and the operation wording key off.
 */
internal class GraphQlWsLabeler : ConnectionLabeler {
    private val operationNames = mutableMapOf<String, String>()

    /** Whether any message of this connection was graphql-ws. */
    var matched: Boolean = false
        private set

    override fun label(message: LabeledMessage): MessageLabel? {
        val text = message.text ?: return null
        val envelope = GraphQlParser.parseWsEnvelope(text) ?: return null
        matched = true
        if (envelope.operationName != null && envelope.id != null) {
            operationNames[envelope.id] = envelope.operationName
        }
        return MessageLabel(envelope.type, envelope.operationName ?: envelope.id?.let { operationNames[it] })
    }
}
