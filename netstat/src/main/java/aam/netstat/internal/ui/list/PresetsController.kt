package aam.netstat.internal.ui.list

import aam.netstat.api.NetstatConfig
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "Netstat"

/**
 * The saved and built-in filter presets, and the rules about which of them a name refers to.
 *
 * Split out of `TransactionListViewModel` because none of it is about the list: it is a small store
 * with a naming policy on top, and that policy — a taken name is refused rather than overwritten,
 * the user's preset beats a built-in that arrives with the same name — is the subtlest thing in
 * this package and the one worth pinning with tests. Holding it here lets those tests run on the
 * JVM against a [PresetStore] that is a map (see `PresetsControllerTest`); the ViewModel keeps the
 * flows and hands every preset question to this.
 *
 * `@Singleton` so the sheet, the suggestions strip and the list all read one answer.
 */
@Singleton
internal class PresetsController @Inject constructor(
    private val store: PresetStore,
    config: NetstatConfig,
) {

    /** Persisted saved filters — the 2n sheet and the 1k suggestions strip. */
    private val _saved = MutableStateFlow(load())
    val saved: StateFlow<List<SavedPreset>> = _saved

    /**
     * Presets the host app shipped in its `NetstatConfig`, as written. Read-only and not persisted:
     * they are whatever the current build says they are, so editing the config is the way to change
     * them and a removed one does not linger in someone's preferences.
     *
     * A preset the parser refuses is dropped with a log line rather than shown broken or thrown
     * from a constructor — losing one row beats crashing the app the inspector is a guest in.
     */
    private val configured: List<SavedPreset> = config.presets.mapNotNull { preset ->
        val result = parseConfiguredPreset(preset.filter)
        val refusal = result.errors.firstOrNull()
        when {
            refusal != null -> {
                Log.w(TAG, "Preset “${preset.name}” ignored: ${refusal.message}")
                null
            }
            !result.isApplicable -> {
                Log.w(TAG, "Preset “${preset.name}” ignored: it selects nothing.")
                null
            }
            else -> preset.name to result.filter
        }
    }

    /**
     * The built-in presets actually offered: the configured ones, minus any whose name a saved
     * preset already holds.
     *
     * A name stands for one preset. Saving under a taken name is refused up front, so the only way
     * to reach a clash is from the other side — a new build shipping a built-in called what the
     * user already called something. **The user's wins**: they made it, they use it, and those are
     * the filters they expect behind that name. Recomputed from the saved list rather than fixed at
     * construction, so deleting the saved preset brings the app's back.
     */
    private val _builtIn = MutableStateFlow(configured.notNamedIn(_saved.value))
    val builtIn: StateFlow<List<SavedPreset>> = _builtIn

    init {
        val shadowed = configured.map { it.first } - _builtIn.value.map { it.first }.toSet()
        shadowed.forEach { Log.w(TAG, "Preset “$it” hidden: a saved preset already has that name.") }
    }

    /** Every name spoken for right now — what a new preset may not be called. */
    fun takenNames(): Set<String> =
        (_saved.value.map { it.first } + _builtIn.value.map { it.first }).toSet()

    /**
     * Saves [filter] under [name]. The free-text query is always dropped by the caller: a preset is
     * a lens on the capture, and "everything containing user_42" is a question about one session
     * rather than a lens worth keeping.
     *
     * A taken name is refused rather than overwritten — silently replacing the filters behind a
     * name someone else's muscle memory points at is the one outcome nobody asked for. The naming
     * dialog blocks it first; this is the backstop, and it reports what it did so a caller can too.
     */
    fun save(name: String, filter: FilterState): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || takenNames().reserves(trimmed)) return false
        store.save(trimmed, filter)
        refresh()
        return true
    }

    fun delete(name: String) {
        store.delete(name)
        refresh()
    }

    /**
     * Puts a deleted preset back under its original name and filters — the 2n Undo. Unlike [save]
     * this does not refuse a taken name: the name was the deleted preset's, and the undo is the
     * user taking back the deletion rather than claiming something new.
     */
    fun restore(preset: SavedPreset) {
        val (name, filter) = preset
        store.save(name, filter)
        refresh()
    }

    private fun refresh() {
        _saved.value = load()
        _builtIn.value = configured.notNamedIn(_saved.value)
    }

    private fun load(): List<SavedPreset> =
        store.getNames().mapNotNull { name -> store.load(name)?.let { name to it } }
}
