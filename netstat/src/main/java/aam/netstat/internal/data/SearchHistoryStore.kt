package aam.netstat.internal.data

import aam.netstat.api.Netstat
import android.content.Context

/**
 * Lightweight persistence for the search overlay's "recent searches" strip (design 1k).
 * SharedPreferences-backed (no DB/schema churn) — stores the most recent distinct queries,
 * newest first, capped at [MAX]. Saved *filters* are the separate, already-persisted
 * [aam.netstat.internal.ui.list.FilterPresets]; this store is only the free-text recents.
 */
internal object SearchHistoryStore {

    private const val PREFS = "netstat_search_history"
    private const val KEY = "recent_queries"
    private const val SEP = "\n"
    private const val MAX = 8

    private val prefs
        get() = Netstat.appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun recent(): List<String> =
        prefs.getString(KEY, null)?.split(SEP)?.filter { it.isNotBlank() } ?: emptyList()

    /** Records a query at the front, de-duplicated (case-insensitive), capped at [MAX]. */
    fun record(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val updated = (listOf(q) + recent().filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
        prefs.edit().putString(KEY, updated.joinToString(SEP)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }
}
