package aam.netstat.internal.export

import aam.netstat.internal.NetstatJson

internal object HeaderParser {
    fun parse(json: String?): List<Pair<String, List<String>>> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val map = NetstatJson.headersAdapter.fromJson(json) ?: return emptyList()
            map.entries.map { (key, values) -> key to values }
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
