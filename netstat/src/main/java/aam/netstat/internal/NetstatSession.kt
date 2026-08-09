package aam.netstat.internal

import kotlin.random.Random

/**
 * Identifies one run of the process that captures.
 *
 * Everything that finishes a row — an interceptor's completion write, a WebSocket's close callback,
 * a stream's last byte — lives in memory. When the process dies, whatever it was holding open stays
 * open in the database forever: an HTTP row at "in_progress", a socket at "open", a stream with no
 * `closedAt`, all still rendering as live traffic on the next launch.
 *
 * A row stamped with a different id than the current one was left by a run that is over, so nothing
 * can ever complete it — which is exactly the set `TransactionRepository.reconcileInterrupted`
 * closes at startup. Deriving that from the id rather than from "everything live at startup" is
 * what makes it safe in an app with more than one process: `Netstat.init` runs in each of them, and
 * a second process must not terminate the rows the first one is still writing.
 */
internal object NetstatSession {
    /** New on every process start; never persisted, so a stale row can never carry it. */
    val id: Long = Random.nextLong()
}
