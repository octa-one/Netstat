package aam.netstat.internal.ui.list

import aam.netstat.internal.NetstatDelegateImpl
import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
internal data class FilterStateJson(
    val method: String? = null,
    val statusFirst: Int? = null,
    val statusLast: Int? = null,
    val statusBuckets: List<String>? = null,
    val minDuration: Long? = null,
    val maxDuration: Long? = null,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val host: String? = null,
    val pathContains: String? = null,
    val includeTags: List<String>? = null,
    val excludeTags: List<String>? = null,
    val contentType: String? = null,
    val hasError: Boolean? = null,
)

private val filterAdapter by lazy {
    NetstatDelegateImpl.component.moshi().adapter(FilterStateJson::class.java)
}

private fun FilterState.toJson(): String {
    val json = FilterStateJson(
        method = method,
        statusFirst = statusCodeRange?.first,
        statusLast = statusCodeRange?.last,
        statusBuckets = statusBuckets.takeIf { it.isNotEmpty() }?.toList(),
        minDuration = minDuration,
        maxDuration = maxDuration,
        minSize = minSize,
        maxSize = maxSize,
        host = host,
        pathContains = pathContains,
        includeTags = includeTags.takeIf { it.isNotEmpty() }?.toList(),
        excludeTags = excludeTags.takeIf { it.isNotEmpty() }?.toList(),
        contentType = contentType,
        hasError = hasError,
    )
    return filterAdapter.toJson(json)
}

private fun filterFromJson(str: String): FilterState {
    val json = filterAdapter.fromJson(str) ?: return FilterState()
    return FilterState(
        method = json.method,
        statusCodeRange = if (json.statusFirst != null && json.statusLast != null)
            json.statusFirst..json.statusLast else null,
        statusBuckets = json.statusBuckets?.toSet() ?: emptySet(),
        minDuration = json.minDuration,
        maxDuration = json.maxDuration,
        minSize = json.minSize,
        maxSize = json.maxSize,
        host = json.host,
        pathContains = json.pathContains,
        includeTags = json.includeTags?.toSet() ?: emptySet(),
        excludeTags = json.excludeTags?.toSet() ?: emptySet(),
        contentType = json.contentType,
        hasError = json.hasError,
    )
}

internal class FilterPresets(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("netstat_filter_presets", Context.MODE_PRIVATE)

    fun save(name: String, filter: FilterState) {
        prefs.edit().putString(name, filter.toJson()).apply()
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
