package aam.netstat.internal.mock

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.ConnectionAddress
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.util.NetstatJson
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The rules on disk, bodies included: apart from the capture, whose cleanup must not reach them. */
internal class MockStore(private val file: File) {
    private val adapter by lazy { NetstatJson.moshi.adapter(MockState::class.java) }

    fun load(): MockState = try {
        if (file.exists()) adapter.fromJson(file.readText()) ?: MockState() else MockState()
    } catch (e: Exception) {
        Log.w("Netstat", "The mock rules could not be read", e)
        MockState()
    }

    fun save(state: MockState) {
        val temp = File(file.path + ".tmp")
        temp.writeText(adapter.toJson(state))
        if (!temp.renameTo(file)) throw IOException("could not replace the mock rules")
    }
}

/**
 * The mock rules: the one answer the interceptor, the list's banner and the mock screens read.
 *
 * shortcut: rules are read once per process, so one changed in the inspector reaches the app's other
 * processes at their next start; watch the file if mocks are ever needed in a `:service`.
 */
@Singleton
internal class MocksController @Inject constructor(
    private val store: MockStore,
    config: NetstatConfig,
    private val scope: CoroutineScope,
) {
    val enabled: Boolean = config.mockingEnabled

    // Off means off: rules left from a build that had mocking on are not even loaded.
    private val _state = MutableStateFlow(if (config.mockingEnabled) store.load() else MockState())
    val state: StateFlow<MockState> = _state

    /** The first rule that fits, or null. [body] is read only for a rule that names an operation. */
    fun find(method: String, url: String, contentType: String?, body: () -> ByteArray?): MockRule? {
        val current = _state.value
        if (current.inForce == 0) return null
        val address = ConnectionAddress.ofRequest(url)
        val operation by lazy(LazyThreadSafetyMode.NONE) {
            body()
                ?.takeIf { GraphQlParser.mayBeGraphQl(method, contentType, it.size.toLong()) }
                ?.let { GraphQlParser.parseRequest(contentType, it)?.operationName }
        }
        return current.rules.firstOrNull { rule -> rule.matches(method, address) { operation } }
    }

    fun rule(id: String): MockRule? = _state.value.rules.firstOrNull { it.id == id }

    /** Replaces the rule with this id, or puts a new one first, so that the latest wins. */
    fun save(rule: MockRule) = change { state ->
        val known = state.rules.any { it.id == rule.id }
        state.copy(rules = if (known) state.rules.map { if (it.id == rule.id) rule else it } else listOf(rule) + state.rules)
    }

    fun delete(id: String) = change { state -> state.copy(rules = state.rules.filterNot { it.id == id }) }

    fun setEnabled(id: String, enabled: Boolean) = change { state ->
        state.copy(rules = state.rules.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun setActive(active: Boolean) = change { it.copy(active = active) }

    private fun change(block: (MockState) -> MockState) {
        _state.update(block)
        scope.launch {
            // Whichever write runs last writes the latest state, whatever order they were launched in.
            synchronized(store) {
                runCatching { store.save(_state.value) }
                    .onFailure { Log.w("Netstat", "The mock rules could not be saved", it) }
            }
        }
    }
}
