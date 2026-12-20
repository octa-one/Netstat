package aam.netstat.internal.data.db

import androidx.annotation.RestrictTo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "http_requests",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
        parentColumns = ["id"],
        childColumns = ["transactionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class HttpRequestEntity(
    @PrimaryKey val transactionId: Long,
    val method: String,
    val url: String,
    val host: String,
    val path: String,
    val scheme: String,
    val headers: String,
    val bodyRef: String?,
    val bodyPreview: String?,
    val contentType: String?,
    val size: Long,
    /** "query" / "mutation" / "subscription" of a GraphQL request — null when it is not one. */
    val gqlOperation: String? = null,
    /** The operation's name, when the document or `operationName` named it (1c/3f titles). */
    val gqlOperationName: String? = null,
    /** Entries in the `variables` object — design 3f's "3 vars · 412 B". */
    val gqlVariableCount: Int? = null,
    /**
     * The client sent a persisted-query hash (`extensions.persistedQuery`). The document may not
     * have gone over the wire at all, which is why the renderer can be left with nothing to show.
     */
    val gqlPersisted: Boolean = false,
    /** The body went past `maxBodySize`: [size] and the file are its start. */
    val truncated: Boolean = false,
    /** How long a [truncated] body was, when known. */
    val fullSize: Long? = null,
    /** Why a body that was sent is not stored — a [BodyOmitted] value. */
    val bodyOmitted: String? = null,
)

/**
 * Why a request body was left alone. Reading one that can only be produced once would take it from
 * the app's own request, so those are never touched, and the body screen says so.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
public object BodyOmitted {
    /** One-shot, duplex, or of unknown length — which is how a body fed by a stream looks. */
    public const val STREAMING: String = "streaming"

    /** So large that producing it a second time would hold up the request. */
    public const val TOO_LARGE: String = "too_large"

    /** Reading or storing it failed; the request itself went ahead. */
    public const val FAILED: String = "failed"
}
