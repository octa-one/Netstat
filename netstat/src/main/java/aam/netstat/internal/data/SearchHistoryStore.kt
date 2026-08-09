package aam.netstat.internal.data

import aam.netstat.internal.data.SearchHistoryStore.Companion.MAX
import android.content.Context
import androidx.core.content.edit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight persistence for the search overlay's "recent searches" strip (design 1k).
 * SharedPreferences-backed (no DB/schema churn) — stores the most recent distinct queries,
 * newest first, capped at [MAX]. Saved *filters* are the separate, already-persisted
 * [aam.netstat.internal.ui.list.FilterPresets]; this store is only the free-text recents.
 *
 * Injected rather than an object reaching for `Netstat.appContext`: its one caller is a ViewModel
 * that comes from the graph, and a dependency it declares is one nobody has to discover.
 */
@Singleton
internal class SearchHistoryStore @Inject constructor(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun recent(): List<String> =
        prefs.getString(KEY, null)?.split(SEP)?.filter { it.isNotBlank() } ?: emptyList()

    /** Records a query at the front, de-duplicated (case-insensitive), capped at [MAX]. */
    fun record(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val updated = (listOf(q) + recent().filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
        prefs.edit { putString(KEY, updated.joinToString(SEP)) }
    }

    fun clear() {
        prefs.edit { remove(KEY) }
    }

    private companion object {
        const val PREFS = "netstat_search_history"
        const val KEY = "recent_queries"
        const val SEP = "\n"
        const val MAX = 8
    }
}
