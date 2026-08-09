package aam.netstat.internal.ui.detail.json

import com.squareup.moshi.JsonReader
import okio.Buffer

internal sealed class JsonNode {
    data class ObjectNode(val entries: List<Pair<String, JsonNode>>) : JsonNode()
    data class ArrayNode(val elements: List<JsonNode>) : JsonNode()
    data class StringNode(val value: String) : JsonNode()
    /**
     * A JSON number, kept as the text that arrived.
     *
     * Parsing it into a `Number` for display loses the wire form: a 21-digit id does not fit a
     * `Long`, becomes a `Double` and renders as `1.2345678901234568E20`, and `1e999` renders as
     * `Infinity`. An inspector that rewrites what the server sent is worse than useless, so the
     * lexeme is what gets shown and [value] exists only for callers that need arithmetic.
     */
    data class NumberNode(val raw: String) : JsonNode() {
        val value: Number get() = raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: 0
    }
    data class BooleanNode(val value: Boolean) : JsonNode()
    data object NullNode : JsonNode()

    companion object {
        fun parse(source: ByteArray): JsonNode {
            val buffer = Buffer().write(source)
            return JsonReader.of(buffer).use { reader ->
                reader.isLenient = true
                readValue(reader)
            }
        }

        private fun readValue(reader: JsonReader): JsonNode = when (reader.peek()) {
            JsonReader.Token.BEGIN_OBJECT -> readObject(reader)
            JsonReader.Token.BEGIN_ARRAY -> readArray(reader)
            JsonReader.Token.STRING -> StringNode(reader.nextString())
            // nextString() on a NUMBER hands back the lexeme untouched, which is the point.
            JsonReader.Token.NUMBER -> NumberNode(reader.nextString())
            JsonReader.Token.BOOLEAN -> BooleanNode(reader.nextBoolean())
            JsonReader.Token.NULL -> { reader.nextNull<Unit>(); NullNode }
            else -> { reader.skipValue(); StringNode("") }
        }

        private fun readObject(reader: JsonReader): ObjectNode {
            val entries = mutableListOf<Pair<String, JsonNode>>()
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                entries.add(key to readValue(reader))
            }
            reader.endObject()
            return ObjectNode(entries)
        }

        private fun readArray(reader: JsonReader): ArrayNode {
            val elements = mutableListOf<JsonNode>()
            reader.beginArray()
            while (reader.hasNext()) {
                elements.add(readValue(reader))
            }
            reader.endArray()
            return ArrayNode(elements)
        }
    }
}

internal fun JsonNode.childCount(): Int = when (this) {
    is JsonNode.ObjectNode -> entries.size
    is JsonNode.ArrayNode -> elements.size
    else -> 0
}
