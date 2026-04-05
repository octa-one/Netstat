package aam.netstat.internal.ui.list

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal class FilterPresets(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("netstat_filter_presets", Context.MODE_PRIVATE)

    fun save(name: String, filter: FilterState) {
        prefs.edit().putString(name, filterToJson(filter)).apply()
    }

    fun load(name: String): FilterState? {
        val json = prefs.getString(name, null) ?: return null
        return filterFromJson(json)
    }

    fun getNames(): List<String> {
        return prefs.all.keys.toList().sorted()
    }

    fun delete(name: String) {
        prefs.edit().remove(name).apply()
    }
}

private fun filterToJson(filter: FilterState): String {
    val obj = JSONObject()
    filter.method?.let { obj.put("method", it) }
    filter.statusCodeRange?.let {
        obj.put("statusFirst", it.first)
        obj.put("statusLast", it.last)
    }
    filter.minDuration?.let { obj.put("minDuration", it) }
    filter.maxDuration?.let { obj.put("maxDuration", it) }
    filter.minSize?.let { obj.put("minSize", it) }
    filter.maxSize?.let { obj.put("maxSize", it) }
    filter.host?.let { obj.put("host", it) }
    filter.pathContains?.let { obj.put("pathContains", it) }
    if (filter.includeTags.isNotEmpty()) obj.put("includeTags", JSONArray(filter.includeTags.toList()))
    if (filter.excludeTags.isNotEmpty()) obj.put("excludeTags", JSONArray(filter.excludeTags.toList()))
    filter.contentType?.let { obj.put("contentType", it) }
    filter.hasError?.let { obj.put("hasError", it) }
    return obj.toString()
}

private fun filterFromJson(json: String): FilterState {
    val obj = JSONObject(json)
    return FilterState(
        method = obj.optString("method").ifBlank { null },
        statusCodeRange = if (obj.has("statusFirst"))
            obj.getInt("statusFirst")..obj.getInt("statusLast") else null,
        minDuration = if (obj.has("minDuration")) obj.getLong("minDuration") else null,
        maxDuration = if (obj.has("maxDuration")) obj.getLong("maxDuration") else null,
        minSize = if (obj.has("minSize")) obj.getLong("minSize") else null,
        maxSize = if (obj.has("maxSize")) obj.getLong("maxSize") else null,
        host = obj.optString("host").ifBlank { null },
        pathContains = obj.optString("pathContains").ifBlank { null },
        includeTags = if (obj.has("includeTags")) {
            val arr = obj.getJSONArray("includeTags")
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } else emptySet(),
        excludeTags = if (obj.has("excludeTags")) {
            val arr = obj.getJSONArray("excludeTags")
            (0 until arr.length()).map { arr.getString(it) }.toSet()
        } else emptySet(),
        contentType = obj.optString("contentType").ifBlank { null },
        hasError = if (obj.has("hasError")) obj.getBoolean("hasError") else null,
    )
}
