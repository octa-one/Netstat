package aam.netstat.okhttp.internal

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where capture writes run, off the app's threads. */
internal val CaptureWrites: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

internal val writeOrder = Mutex()

/**
 * Schedules a capture write that runs whole, after every write scheduled before it.
 *
 * A network interceptor runs once per hop, and every hop of a redirect or an auth retry carries the
 * same transaction id. Each hop's body ends (the follow-up logic closes a 3xx unread) and each
 * completes the row, so the order of those writes decides which hop the row ends up describing.
 * A single-threaded dispatcher alone does not keep it: a write suspends inside its Room
 * transaction, and the next one starts there. The mutex is fair, so writes finish in the order
 * they were scheduled and the final hop is the one that sticks.
 */
internal inline fun CoroutineScope.launchCaptureWrite(crossinline block: suspend () -> Unit): Job =
    launch(CaptureWrites) { writeOrder.withLock { block() } }
