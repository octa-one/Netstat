package aam.netstat.internal.export

import org.json.JSONObject

internal object HeaderParser {
    fun parse(json: String?): List<Pair<String, List<String>>> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val obj = JSONObject(json)
            obj.keys().asSequence().map { key ->
                val arr = obj.getJSONArray(key)
                key to (0 until arr.length()).map { arr.getString(it) }
            }.toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseFlat(json: String?): List<Pair<String, String>> {
        return parse(json).flatMap { (name, values) ->
            values.map { name to it }
        }
    }
}
