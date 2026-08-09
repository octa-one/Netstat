package aam.netstat.internal.notification

import aam.netstat.api.Netstat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The observable capture on/off switch behind design 2p (paused list), 3h (overflow menu) and
 * 2o (notification action).
 *
 * [Netstat.isPaused] stays the hot flag the capture path reads on every request; this mirrors it
 * into a [StateFlow] so Compose can react to it. Every writer — the notification broadcast action
 * and the in-app overflow menu — goes through [setPaused] so the two stay in sync, which is why
 * this is a `@Singleton` from the graph rather than something each caller can make its own of.
 */
@Singleton
internal class CaptureControl @Inject constructor() {

    private val _paused = MutableStateFlow(Netstat.isPaused)

    /** Live pause state for the list UI. */
    val paused: StateFlow<Boolean> = _paused

    val isPaused: Boolean get() = _paused.value

    fun setPaused(value: Boolean) {
        Netstat.isPaused = value
        _paused.value = value
    }

    fun toggle() = setPaused(!_paused.value)
}
