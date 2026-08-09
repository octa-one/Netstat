package aam.netstat.internal.export

import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Types

private val headersAdapter: JsonAdapter<Map<String, List<String>>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(
        Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Types.newParameterizedType(List::class.java, String::class.java),
        )
    )
}

internal object HeaderParser {
    fun parse(json: String?): List<Pair<String, List<String>>> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            headersAdapter.fromJson(json)?.map { (key, values) -> key to values }
        }.getOrNull().orEmpty()
    }

    fun parseFlat(json: String?): List<Pair<String, String>> {
        return parse(json).flatMap { (name, values) ->
            values.map { name to it }
        }
    }
}
