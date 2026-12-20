package aam.netstat.internal.ui.list

import aam.netstat.api.NetstatConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The naming policy over presets, run against a store that is a map.
 *
 * [PresetNamesTest] pins the two predicates this is built on; these are the decisions made with
 * them — what a save is allowed to overwrite, what a delete brings back, what a build's own presets
 * do when they arrive to find their name taken.
 */
class PresetsControllerTest {

    /** [PresetStore] as a map: saves are ordered by name, the way SharedPreferences hands them back. */
    private class FakeStore(vararg initial: Pair<String, FilterState>) : PresetStore {
        val entries = linkedMapOf(*initial)
        var writes = 0
        override fun save(name: String, filter: FilterState) {
            entries[name] = filter
            writes++
        }
        override fun load(name: String): FilterState? = entries[name]
        override fun getNames(): List<String> = entries.keys.sorted()
        override fun delete(name: String) {
            entries.remove(name)
        }
    }

    private fun configOf(vararg presets: Pair<String, String>) = NetstatConfig().apply {
        presets.forEach { (name, filter) -> preset(name, filter) }
    }

    private fun controller(store: PresetStore = FakeStore(), config: NetstatConfig = NetstatConfig()) =
        PresetsController(store, config)

    @Test
    fun `saved presets are read back from the store`() {
        val store = FakeStore("Slow calls" to FilterState(minDuration = 1000))
        val controller = controller(store)

        assertEquals(listOf("Slow calls"), controller.saved.value.map { it.first })
        assertEquals(1000L, controller.saved.value.single().second.minDuration)
    }

    @Test
    fun `saving publishes the new preset`() {
        val controller = controller()

        assertTrue(controller.save("Checkout", FilterState(methods = setOf("POST"))))
        assertEquals(listOf("Checkout"), controller.saved.value.map { it.first })
        assertTrue(controller.takenNames().reserves("checkout"))
    }

    @Test
    fun `a taken name is refused rather than overwritten`() {
        val store = FakeStore("Checkout" to FilterState(methods = setOf("POST")))
        val controller = controller(store)
        val writesBefore = store.writes

        // Same name in another case is the same name — the filters behind it are left alone.
        assertFalse(controller.save("checkout", FilterState(methods = setOf("GET"))))
        assertEquals(writesBefore, store.writes)
        assertEquals(setOf("POST"), controller.saved.value.single().second.methods)
    }

    @Test
    fun `a built-in's name is taken too`() {
        val controller = controller(config = configOf("Failures" to "status=5xx"))

        assertFalse(controller.save("failures", FilterState(statusBuckets = ERROR_BUCKETS)))
        assertTrue(controller.saved.value.isEmpty())
    }

    @Test
    fun `a blank name is refused`() {
        val store = FakeStore()
        val controller = controller(store)

        assertFalse(controller.save("   ", FilterState(methods = setOf("GET"))))
        assertEquals(0, store.writes)
    }

    @Test
    fun `a name is stored trimmed`() {
        val store = FakeStore()
        controller(store).save("  Checkout  ", FilterState(methods = setOf("POST")))

        assertEquals(listOf("Checkout"), store.entries.keys.toList())
    }

    @Test
    fun `a saved preset hides the built-in that shares its name, and deleting it brings that back`() {
        val store = FakeStore("Failures" to FilterState(statusBuckets = ERROR_BUCKETS))
        val controller = controller(store, configOf("failures" to "status=5xx", "Slow calls" to "dur>1s"))

        // Theirs wins: the built-in is dropped while a saved preset holds the name.
        assertEquals(listOf("Slow calls"), controller.builtIn.value.map { it.first })

        controller.delete("Failures")

        assertTrue(controller.saved.value.isEmpty())
        assertEquals(listOf("failures", "Slow calls"), controller.builtIn.value.map { it.first })
    }

    @Test
    fun `restore puts a deleted preset back under its own name`() {
        val store = FakeStore("Checkout" to FilterState(methods = setOf("POST")))
        val controller = controller(store)
        val deleted = controller.saved.value.single()

        controller.delete("Checkout")
        assertTrue(controller.saved.value.isEmpty())

        // The name was this preset's, so the undo is not a save claiming a taken one.
        controller.restore(deleted)
        assertEquals(listOf("Checkout"), controller.saved.value.map { it.first })
        assertEquals(setOf("POST"), controller.saved.value.single().second.methods)
    }

    @Test
    fun `a configured preset that cannot be read is dropped, not thrown`() {
        val controller = controller(
            config = configOf(
                "Broken" to "status=not-a-status",
                // A bucket and a range, which the query ANDs into something that matches nothing —
                // in one clause, and split over two.
                "Contradictory" to "status=4xx,200-204",
                "Contradictory in two clauses" to "status=4xx;status=200-204",
                "Slow calls" to "dur>1s",
            ),
        )

        assertEquals(listOf("Slow calls"), controller.builtIn.value.map { it.first })
    }

    @Test
    fun `built-ins are never written to the store`() {
        val store = FakeStore()
        val controller = controller(store, configOf("Slow calls" to "dur>1s"))

        assertEquals(0, store.writes)
        assertTrue(controller.saved.value.isEmpty())
        assertNull(store.load("Slow calls"))
    }
}
