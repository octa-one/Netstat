package aam.netstat.internal.util

import androidx.annotation.RestrictTo
import kotlinx.coroutines.CancellationException

/**
 * [runCatching] for code that suspends: a failure becomes a [Result], a cancellation is rethrown.
 *
 * `runCatching` catches the cancellation too, so a cancelled coroutine carries on with whatever
 * comes after it. It stays right for code that does not suspend. A `withTimeout` that runs out is
 * a cancellation as well: catch that one around the timeout itself.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public suspend inline fun <R> runSuspendCatching(block: suspend () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
