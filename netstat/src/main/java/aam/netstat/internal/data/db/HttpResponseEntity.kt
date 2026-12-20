package aam.netstat.internal.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "http_responses",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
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
    /**
     * Moshi-serialized [PinningCapture] — the client's certificate-pinning state for this
     * connection. Null means the capture path never looked at a pinner ("never captured"), which
     * must stay distinguishable from a captured connection that simply has no pins for the host:
     * only the latter may be rendered as the "NOT CONFIGURED" security claim (design 3a).
     */
    val pinning: String? = null,
    /**
     * Entries in a GraphQL response's `errors` array.
     *
     * Null and 0 are different answers: null means the body was never parsed (not GraphQL, too
     * large, unreadable) and 0 means it was parsed and carried none. Only 0 may be rendered as a
     * clean result — a 200 whose body we never read must not be advertised as error-free.
     */
    val gqlErrorCount: Int? = null,
    /** `extensions.code` of the first error — the list card's "2 errors · UNAUTHENTICATED" strip. */
    val gqlErrorCode: String? = null,
    /** Moshi-serialized [GraphQlErrorCapture] list, rendered by design 3f's errors card. */
    val gqlErrors: String? = null,
    /**
     * Set when the app closed the response body before its end: how many bytes it had read by
     * then. Capture only keeps what the app reads, so this is what tells "the app never looked at
     * the body" (0) apart from a body that really was empty. The stored body can hold fewer bytes
     * than this when `maxBodySize` was reached first. Null when the app read to the end, or when
     * the body was never teed (a manual log, a response that cannot have a body).
     */
    val bodyClosedAt: Long? = null,
    /** The body went past `maxBodySize`: [size] and the file are its start. */
    val truncated: Boolean = false,
    /** How long a [truncated] body was. Null when unknown, as for a gzip body that was cut. */
    val fullSize: Long? = null,
    /** Whether a GraphQL response carried `data` beside its errors; null when it was not parsed. */
    val gqlHasData: Boolean? = null,
)
