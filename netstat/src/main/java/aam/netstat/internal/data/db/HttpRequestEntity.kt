package aam.netstat.internal.data.db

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
)
