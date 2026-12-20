package aam.netstat.internal.data.db

import androidx.annotation.RestrictTo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Connection phases in chronological order. [REQUEST] sits between connection setup and
 * response phases but has no duration of its own (request → first response byte is [TTFB]) —
 * it only ever appears as a [TransactionTimingEntity.failedPhase]. Persisted by name via
 * Room's built-in enum converter.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public enum class ConnectionPhase {
    DNS, TCP, TLS, REQUEST, TTFB, TRANSFER
}

/**
 * Per-phase connection timing captured by an adapter module's event-listener path
 * (e.g. NetstatEventListener in netstat-okhttp). One row per transaction.
 * Every phase is nullable: pooled-connection reuse skips DNS/TCP/TLS, and a failed call
 * only reaches the phase named by [failedPhase]. Drives the design's timing-breakdown card
 * (1d) and the partial "stopped at DNS" card (1L). Values are real measurements — never synthesized.
 */
@Entity(
    tableName = "transaction_timings",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class TransactionTimingEntity(
    @PrimaryKey val transactionId: Long,
    val dnsMs: Long? = null,
    val tcpMs: Long? = null,
    val tlsMs: Long? = null,
    val ttfbMs: Long? = null,
    val transferMs: Long? = null,
    /** Phase the call stopped at when it failed; null for successful calls. */
    val failedPhase: ConnectionPhase? = null,
)
