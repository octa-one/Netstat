package aam.netstat.internal.protocol

import aam.netstat.internal.protocol.GraphQlParser.parseRequest
import aam.netstat.internal.ui.detail.json.JsonNode
import com.squareup.moshi.JsonReader
import okio.Buffer

/**
 * GraphQL is not a transport — it is a convention layered on ordinary HTTP POSTs and on WebSocket
 * text frames. Nothing about the request line identifies it, so everything here is derived by
 * looking at the payload, and every derivation is allowed to fail: a body we cannot read stays a
 * plain HTTP transaction rather than becoming a GraphQL one on a guess.
 */
internal object GraphQlParser {

    /** Bodies above this never get parsed for operation metadata — the list must stay cheap. */
    const val MAX_INSPECT_BYTES = 512 * 1024L

    /** Past this, a captured frame is scanned for its envelope rather than parsed into a tree. */
    const val WS_TREE_LIMIT = 64 * 1024

    private val OPERATION_RE = Regex("""\b(query|mutation|subscription)\s+([_A-Za-z][_0-9A-Za-z]*)""")
    private val ANONYMOUS_RE = Regex("""^\s*\{""")
    private val COMMENT_RE = Regex("""#[^\n]*""")

    /**
     * Documents must start with one of these once comments are stripped. Without the check a
     * perfectly ordinary search endpoint taking `{"query":"pizza"}` would be relabelled GraphQL,
     * losing its method chip and gaining an operation name it never had.
     */
    private val DOCUMENT_PREFIXES = listOf("query", "mutation", "subscription", "fragment", "{")

    /**
     * What a captured request told us about its GraphQL operation.
     *
     * @param document the operation text, when the client actually sent one. Null for a persisted
     *   query, where only a hash went over the wire — the renderer then has nothing to show and
     *   says so instead of inventing a document.
     * @param variables raw JSON text of the `variables` object, for the renderer's variables list.
     * @param persisted an automatic-persisted-query hash was sent (`extensions.persistedQuery`).
     */
    internal data class Request(
        val operationType: String?,
        val operationName: String?,
        val document: String?,
        val variables: List<Pair<String, String>> = emptyList(),
        val persisted: Boolean = false,
    )

    /** One entry of a response's `errors` array, flattened to what designs 3c/3f render. */
    internal data class Error(
        val message: String,
        val code: String? = null,
        val path: String? = null,
        val location: String? = null,
    )

    /**
     * Cheap pre-check on metadata alone, so a body is only read when it could plausibly be one.
     * `application/graphql` and `application/graphql-response+json` are conclusive; JSON needs the
     * body itself, which [parseRequest] then confirms.
     */
    fun mayBeGraphQl(method: String?, contentType: String?, bodySize: Long): Boolean {
        val type = contentType.orEmpty().lowercase()
        if (type.contains("application/graphql")) return true
        if (!method.equals("POST", ignoreCase = true)) return false
        if (bodySize <= 0 || bodySize > MAX_INSPECT_BYTES) return false
        return type.contains("json")
    }

    /** Null when [body] is not a GraphQL request — never a partially-filled guess. */
    fun parseRequest(contentType: String?, body: ByteArray?): Request? {
        if (body == null || body.isEmpty()) return null
        val type = contentType.orEmpty().lowercase()

        // application/graphql sends the bare document, with no envelope around it.
        if (type.contains("application/graphql") && !type.contains("json")) {
            val document = String(body, Charsets.UTF_8)
            if (!looksLikeDocument(document)) return null
            return describe(document, emptyList(), persisted = false)
        }

        val root = runCatching { JsonNode.parse(body) }.getOrNull() ?: return null
        // Batched operations arrive as an array; the row describes the first, which is the one the
        // preview and the operation name would show anyway.
        val envelope = when (root) {
            is JsonNode.ObjectNode -> root
            is JsonNode.ArrayNode -> root.elements.firstOrNull() as? JsonNode.ObjectNode
            else -> null
        } ?: return null

        val document = (envelope.field("query") as? JsonNode.StringNode)?.value
        val persisted = envelope.field("extensions")
            ?.let { it as? JsonNode.ObjectNode }
            ?.field("persistedQuery") != null
        if (document == null && !persisted) return null
        if (document != null && !looksLikeDocument(document)) return null

        val variables = (envelope.field("variables") as? JsonNode.ObjectNode)
            ?.entries
            ?.map { (name, value) -> name to value.renderCompact() }
            .orEmpty()
        val declaredName = (envelope.field("operationName") as? JsonNode.StringNode)
            ?.value
            ?.takeIf { it.isNotBlank() }

        return describe(document, variables, persisted, declaredName)
    }

    /**
     * The `errors` array of a GraphQL response, or null when the body is not a GraphQL envelope or
     * could not be read. Null and an empty list are different answers and must stay that way: an
     * empty list means "parsed, no errors", null means "we never looked", and only the first may be
     * rendered as a clean result.
     */
    fun parseErrors(body: ByteArray?): List<Error>? = parseOutcome(body)?.errors

    /** What a response carried: its [errors], and whether there was `data` (not null) beside them. */
    class Outcome(val errors: List<Error>, val hasData: Boolean)

    fun parseOutcome(body: ByteArray?): Outcome? {
        if (body == null || body.isEmpty()) return null
        val root = runCatching { JsonNode.parse(body) }.getOrNull() as? JsonNode.ObjectNode ?: return null
        // A GraphQL response carries `data`, `errors` or both, and nothing else at the top level.
        val data = root.field("data")
        val errors = root.field("errors")
        if (data == null && errors == null) return null
        val hasData = data != null && data !is JsonNode.NullNode
        val list = (errors as? JsonNode.ArrayNode)?.elements ?: return Outcome(emptyList(), hasData)
        val parsed = list.mapNotNull { entry ->
            val obj = entry as? JsonNode.ObjectNode ?: return@mapNotNull null
            val message = (obj.field("message") as? JsonNode.StringNode)?.value ?: return@mapNotNull null
            Error(
                message = message,
                code = (obj.field("extensions") as? JsonNode.ObjectNode)
                    ?.let { it.field("code") as? JsonNode.StringNode }
                    ?.value,
                path = (obj.field("path") as? JsonNode.ArrayNode)
                    ?.elements
                    ?.joinToString(".") { it.renderCompact().trim('"') }
                    ?.takeIf { it.isNotBlank() },
                location = (obj.field("locations") as? JsonNode.ArrayNode)
                    ?.elements
                    ?.firstOrNull()
                    ?.let { it as? JsonNode.ObjectNode }
                    ?.let { loc ->
                        val line = (loc.field("line") as? JsonNode.NumberNode)?.value
                        val column = (loc.field("column") as? JsonNode.NumberNode)?.value
                        if (line != null && column != null) "line $line : col $column" else null
                    },
            )
        }
        return Outcome(parsed, hasData)
    }

    /**
     * The graphql-ws / graphql-transport-ws envelope of one WebSocket text frame:
     * `{"id":"1","type":"next","payload":{…}}`. Null when the frame is not one.
     */
    internal data class WsMessage(
        val type: String,
        val id: String?,
        /** Operation name, present only on `subscribe` / `start` frames that carry the document. */
        val operationName: String?,
        /** What the row shows instead of the raw envelope — the payload, unwrapped. */
        val preview: String?,
    )

    private val WS_MESSAGE_TYPES = setOf(
        "connection_init", "connection_ack", "connection_error", "connection_terminate",
        "subscribe", "start", "next", "data", "error", "complete", "stop", "ka", "ping", "pong",
    )

    fun parseWsMessage(payload: String?): WsMessage? {
        if (payload == null || payload.length < 2 || payload.first() != '{') return null
        val root = runCatching { JsonNode.parse(payload.toByteArray(Charsets.UTF_8)) }
            .getOrNull() as? JsonNode.ObjectNode ?: return null
        return wsMessageOf(root)
    }

    /**
     * The envelope of a captured frame, for labelling it as it is stored. [parseWsMessage] reads a
     * preview, which an 8 KB cut leaves as broken JSON on any large `next` result — that frame lost
     * its label and name. This reads the whole captured text instead: a tree up to
     * [WS_TREE_LIMIT], and past it, or when the text does not parse (cut at `maxBodySize`), a
     * streaming scan for the top-level `type` and `id` that stops once it has both. The scan never
     * builds the payload, so a large frame costs the writer a pass over its first bytes, not a tree;
     * its name comes from the `subscribe` that shares its id.
     */
    fun parseWsEnvelope(text: String): WsMessage? {
        if (text.length < 2 || text.first() != '{') return null
        if (text.length <= WS_TREE_LIMIT) {
            val root = runCatching { JsonNode.parse(text.toByteArray(Charsets.UTF_8)) }.getOrNull()
            if (root != null) return (root as? JsonNode.ObjectNode)?.let(::wsMessageOf)
        }
        return scanWsEnvelope(text)
    }

    private fun scanWsEnvelope(text: String): WsMessage? = runCatching {
        JsonReader.of(Buffer().writeUtf8(text)).use { reader ->
            var type: String? = null
            var id: String? = null
            reader.beginObject()
            while ((type == null || id == null) && reader.hasNext()) {
                when (reader.nextName()) {
                    "type" -> type = reader.stringOrSkip()
                    "id" -> id = reader.stringOrSkip()
                    else -> reader.skipValue()
                }
            }
            type?.takeIf { it in WS_MESSAGE_TYPES }?.let { WsMessage(it, id, operationName = null, preview = null) }
        }
    }.getOrNull()

    private fun JsonReader.stringOrSkip(): String? =
        if (peek() == JsonReader.Token.STRING) nextString() else null.also { skipValue() }

    private fun wsMessageOf(root: JsonNode.ObjectNode): WsMessage? {
        val type = (root.field("type") as? JsonNode.StringNode)?.value ?: return null
        if (type !in WS_MESSAGE_TYPES) return null
        val id = (root.field("id") as? JsonNode.StringNode)?.value
        val payloadNode = root.field("payload")
        val document = (payloadNode as? JsonNode.ObjectNode)
            ?.let { it.field("query") as? JsonNode.StringNode }
            ?.value
        val declaredName = (payloadNode as? JsonNode.ObjectNode)
            ?.let { it.field("operationName") as? JsonNode.StringNode }
            ?.value
            ?.takeIf { it.isNotBlank() }
        val operationName = declaredName ?: document?.let { operationNameOf(it) }
        // `error` payloads are an array of GraphQL errors; showing the first message beats showing
        // the envelope, which is the same six characters on every error frame.
        val preview = when {
            type == "error" -> (payloadNode as? JsonNode.ArrayNode)
                ?.elements
                ?.firstOrNull()
                ?.let { it as? JsonNode.ObjectNode }
                ?.let { it.field("message") as? JsonNode.StringNode }
                ?.value
                ?: payloadNode?.renderCompact()
            document != null -> document.lineSequence().joinToString(" ") { it.trim() }.trim()
            else -> payloadNode?.renderCompact()
        }
        return WsMessage(type = type, id = id, operationName = operationName, preview = preview)
    }

    /** Highlight-friendly: is [text] a GraphQL document rather than an arbitrary string? */
    fun looksLikeDocument(text: String): Boolean {
        val stripped = COMMENT_RE.replace(text, "").trimStart()
        if (stripped.isEmpty()) return false
        return DOCUMENT_PREFIXES.any { stripped.startsWith(it) }
    }

    /** `query FeedItems` → "FeedItems"; anonymous and unparseable documents give null. */
    fun operationNameOf(document: String): String? =
        OPERATION_RE.find(COMMENT_RE.replace(document, ""))?.groupValues?.get(2)

    private fun describe(
        document: String?,
        variables: List<Pair<String, String>>,
        persisted: Boolean,
        declaredName: String? = null,
    ): Request {
        val stripped = document?.let { COMMENT_RE.replace(it, "") }
        val match = stripped?.let { OPERATION_RE.find(it) }
        val operationType = when {
            match != null -> match.groupValues[1]
            // `{ user { id } }` — the shorthand form, which is a query by definition.
            stripped != null && ANONYMOUS_RE.containsMatchIn(stripped) -> "query"
            else -> null
        }
        return Request(
            operationType = operationType,
            operationName = declaredName ?: match?.groupValues?.get(2),
            document = document,
            variables = variables,
            persisted = persisted,
        )
    }

    private fun JsonNode.ObjectNode.field(name: String): JsonNode? =
        entries.firstOrNull { it.first == name }?.second

    /** Single-line JSON text of a node — what a variable's value column shows. */
    private fun JsonNode.renderCompact(): String = when (this) {
        is JsonNode.StringNode -> value
        is JsonNode.NumberNode -> raw
        is JsonNode.BooleanNode -> value.toString()
        is JsonNode.NullNode -> "null"
        is JsonNode.ArrayNode -> elements.joinToString(", ", "[", "]") { it.renderQuoted() }
        is JsonNode.ObjectNode -> entries.joinToString(", ", "{", "}") { (k, v) -> "\"$k\": ${v.renderQuoted()}" }
    }

    private fun JsonNode.renderQuoted(): String =
        if (this is JsonNode.StringNode) "\"$value\"" else renderCompact()
}
