package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "http_responses",
    foreignKeys = [ForeignKey(
        entity = TransactionEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class HttpResponseEntity(
    @PrimaryKey val transactionId: Long,
    val statusCode: Int,
    val headers: String,
    val bodyRef: String?,
    val bodyPreview: String?,
    val contentType: String?,
    val size: Long,
    val durationMs: Long,
    /** Real negotiated TLS version, e.g. "TLSv1.3" (from `Handshake.tlsVersion`). */
    val tlsVersion: String?,
    val cipherSuite: String?,
    /** Negotiated HTTP/ALPN protocol, e.g. "h2" / "http/1.1" (from `Connection.protocol()`). */
    val httpProtocol: String? = null,
    val certificateChain: String? = null,
)
