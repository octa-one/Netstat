package aam.netstat.internal.ui.list

import aam.netstat.internal.util.NetstatJson
import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.JsonClass
import androidx.core.content.edit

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
    /** Application protocol (3c/3j). The connection scope is deliberately not saved: a preset
     *  outlives the capture, and last session's transaction id points at nothing. */
    val kind: String? = null,
    val operationName: String? = null,
)

private val filterAdapter by lazy(LazyThreadSafetyMode.PUBLICATION) {
    NetstatJson.moshi.adapter(FilterStateJson::class.java)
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
        kind = kind,
        operationName = operationName,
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
        kind = json.kind,
        operationName = json.operationName,
    )
}

/**
 * Where saved presets live, as [PresetsController] needs them.
 *
 * An interface over four calls because the rules that matter — which name wins, what a save is
 * allowed to overwrite — are the controller's, and they are worth testing without a device
 * underneath them. [FilterPresets] is the real one; a test hands in a map.
 */
internal interface PresetStore {
    fun save(name: String, filter: FilterState)
    fun load(name: String): FilterState?
    /** Every saved name, ordered — so a restored preset lands back where it was. */
    fun getNames(): List<String>
    fun delete(name: String)
}

internal class FilterPresets(context: Context) : PresetStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("netstat_filter_presets", Context.MODE_PRIVATE)

    override fun save(name: String, filter: FilterState) {
        prefs.edit { putString(name, filter.toJson()) }
    }

    override fun load(name: String): FilterState? {
        val json = prefs.getString(name, null) ?: return null
        return filterFromJson(json)
    }

    override fun getNames(): List<String> {
        return prefs.all.keys.toList().sorted()
    }

    override fun delete(name: String) {
        prefs.edit { remove(name)}
    }
}
