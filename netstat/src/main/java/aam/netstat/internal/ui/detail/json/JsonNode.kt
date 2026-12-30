package aam.netstat.internal.ui.detail.json

import com.squareup.moshi.JsonReader
import okio.Buffer

/**
 * A parsed JSON value.
 *
 * [id] identifies the node for the whole life of the parse: it is what the viewer folds by and what
 * the lazy list keys rows on. It has to come from here rather than from the flattener, because the
 * flattener runs again on every fold and a position in *its* output is not the same node before and
 * after something above it collapses. Stamped in document order while reading, so it costs one
 * counter and nothing per re-walk — where the JSONPath string it replaced cost an allocation per
 * line, on every line, forever.
 */
internal sealed class JsonNode {
    abstract val id: Int

    data class ObjectNode(override val id: Int, val entries: List<Pair<String, JsonNode>>) : JsonNode()
    data class ArrayNode(override val id: Int, val elements: List<JsonNode>) : JsonNode()
    data class StringNode(override val id: Int, val value: String) : JsonNode()
    /**
     * A JSON number, kept as the text that arrived.
     *
     * Parsing it into a `Number` for display loses the wire form: a 21-digit id does not fit a
     * `Long`, becomes a `Double` and renders as `1.2345678901234568E20`, and `1e999` renders as
     * `Infinity`. An inspector that rewrites what the server sent is worse than useless, so the
     * lexeme is what gets shown and [value] exists only for callers that need arithmetic.
     */
    data class NumberNode(override val id: Int, val raw: String) : JsonNode() {
        val value: Number get() = raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: 0
    }
    data class BooleanNode(override val id: Int, val value: Boolean) : JsonNode()
    data class NullNode(override val id: Int) : JsonNode()

    companion object {
        /** The first value of [source]; whatever follows it is not looked at. */
        fun parse(source: ByteArray): JsonNode = read(source) { reader -> readValue(reader) }

        /**
         * Every value of [source]: one, or several in a row (NDJSON). Several have to be objects or
         * arrays: the reader is lenient, and plain text would pass for a value per word.
         */
        fun parseAll(source: ByteArray): List<JsonNode> = read(source) { reader ->
            val nodes = mutableListOf(readValue(reader))
            while (reader.peek() != JsonReader.Token.END_DOCUMENT) nodes += readValue(reader)
            require(nodes.size == 1 || nodes.all { it is ObjectNode || it is ArrayNode }) { "not JSON" }
            nodes
        }

        private fun <T> read(source: ByteArray, block: Ids.(JsonReader) -> T): T =
            JsonReader.of(Buffer().write(source)).use { reader ->
                reader.isLenient = true
                Ids().block(reader)
            }

        /** The [id] counter of one parse. A container takes its id before its children, so ids read down the page. */
        private class Ids {
            private var next = 0

            fun take(): Int = next++

            fun readValue(reader: JsonReader): JsonNode = when (reader.peek()) {
                JsonReader.Token.BEGIN_OBJECT -> readObject(reader)
                JsonReader.Token.BEGIN_ARRAY -> readArray(reader)
                JsonReader.Token.STRING -> StringNode(take(), reader.nextString())
                // nextString() on a NUMBER hands back the lexeme untouched, which is the point.
                JsonReader.Token.NUMBER -> NumberNode(take(), reader.nextString())
                JsonReader.Token.BOOLEAN -> BooleanNode(take(), reader.nextBoolean())
                JsonReader.Token.NULL -> { reader.nextNull<Unit>(); NullNode(take()) }
                else -> { reader.skipValue(); StringNode(take(), "") }
            }

            private fun readObject(reader: JsonReader): ObjectNode {
                val id = take()
                val entries = mutableListOf<Pair<String, JsonNode>>()
                reader.beginObject()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    entries.add(key to readValue(reader))
                }
                reader.endObject()
                return ObjectNode(id, entries)
            }

            private fun readArray(reader: JsonReader): ArrayNode {
                val id = take()
                val elements = mutableListOf<JsonNode>()
                reader.beginArray()
                while (reader.hasNext()) {
                    elements.add(readValue(reader))
                }
                reader.endArray()
                return ArrayNode(id, elements)
            }
        }
    }
}

internal fun JsonNode.childCount(): Int = when (this) {
    is JsonNode.ObjectNode -> entries.size
    is JsonNode.ArrayNode -> elements.size
    else -> 0
}
