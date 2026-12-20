package aam.netstat.internal.data

import aam.netstat.internal.data.db.ConnectionPhase
import androidx.annotation.RestrictTo

/**
 * Immutable snapshot of a call's per-phase timing, in milliseconds. Any phase may be null
 * (pooled connection, or the call failed before reaching it). [lastPhase] names the furthest
 * phase the call started — used as the "stopped at" phase for failures.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public data class PhaseTimingResult(
    val dnsMs: Long? = null,
    val tcpMs: Long? = null,
    val tlsMs: Long? = null,
    val ttfbMs: Long? = null,
    val transferMs: Long? = null,
    val lastPhase: ConnectionPhase? = null,
)
