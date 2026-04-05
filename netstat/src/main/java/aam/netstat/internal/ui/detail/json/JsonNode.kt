package aam.netstat.internal.ui.detail.json

import org.json.JSONArray
import org.json.JSONObject

internal sealed class JsonNode {
    data class ObjectNode(val entries: List<Pair<String, JsonNode>>) : JsonNode()
    data class ArrayNode(val elements: List<JsonNode>) : JsonNode()
    data class StringNode(val value: String) : JsonNode()
    data class NumberNode(val value: Number) : JsonNode()
    data class BooleanNode(val value: Boolean) : JsonNode()
    data object NullNode : JsonNode()

    companion object {
        fun parse(json: String): JsonNode {
            val trimmed = json.trim()
            return when {
                trimmed.startsWith("{") -> parseObject(JSONObject(trimmed))
                trimmed.startsWith("[") -> parseArray(JSONArray(trimmed))
                else -> StringNode(trimmed)
            }
        }

        private fun parseObject(obj: JSONObject): ObjectNode {
            val entries = obj.keys().asSequence().map { key ->
                key to parseValue(obj.get(key))
            }.toList()
            return ObjectNode(entries)
        }

        private fun parseArray(arr: JSONArray): ArrayNode {
            val elements = (0 until arr.length()).map { parseValue(arr.get(it)) }
            return ArrayNode(elements)
        }

        private fun parseValue(value: Any?): JsonNode = when (value) {
            is JSONObject -> parseObject(value)
            is JSONArray -> parseArray(value)
            is String -> StringNode(value)
            is Number -> NumberNode(value)
            is Boolean -> BooleanNode(value)
            JSONObject.NULL, null -> NullNode
            else -> StringNode(value.toString())
        }
    }
}

internal fun JsonNode.childCount(): Int = when (this) {
    is JsonNode.ObjectNode -> entries.size
    is JsonNode.ArrayNode -> elements.size
    else -> 0
}
