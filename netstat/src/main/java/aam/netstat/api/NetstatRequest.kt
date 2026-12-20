package aam.netstat.api

import androidx.annotation.RestrictTo

/**
 * A captured request, as handed to [Netstat.logTransaction] and to a [TagRule.predicate]. Build one
 * with [fromBody], which stores the body bytes and fills in the size and preview.
 *
 * The constructor and [bodyRef] are for capture adapters inside the library group: a body ref names
 * a file in Netstat's own storage, and a caller outside it has no way to produce a valid one.
 */
public class NetstatRequest @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP) constructor(
    public val method: String,
    public val url: String,
    public val headers: Map<String, List<String>>,
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyRef: String? = null,
    public val bodySize: Long = 0L,
    public val bodyPreview: String? = null,
    public val contentType: String? = null,
    /** The body was longer than `maxBodySize`; what is stored is its start. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyTruncated: Boolean = false,
    /** How long a truncated body was, when that is known. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyFullSize: Long? = null,
    /** Why a body that was sent is not stored, one of the `BodyOmitted` values; null when it is, or there was none. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyOmitted: String? = null,
) {
    public companion object {
        @JvmStatic
        public fun fromBody(
            method: String,
            url: String,
            headers: Map<String, List<String>> = emptyMap(),
            body: ByteArray? = null,
            contentType: String? = null,
        ): NetstatRequest {
            val stored = storeBody(body)
            return NetstatRequest(
                method = method,
                url = url,
                headers = headers,
                bodyRef = stored.ref,
                bodySize = stored.size,
                bodyPreview = stored.preview,
                contentType = contentType,
                bodyTruncated = stored.fullSize != null,
                bodyFullSize = stored.fullSize,
            )
        }
    }
}
