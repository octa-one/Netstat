package aam.netstat.api

import androidx.annotation.RestrictTo

/**
 * A captured response, as handed to [Netstat.logTransaction] and to a [TagRule.predicate]. Build one
 * with [fromBody], which stores the body bytes and fills in the size and preview.
 *
 * The constructor and [bodyRef] are for capture adapters inside the library group: a body ref names
 * a file in Netstat's own storage, and a caller outside it has no way to produce a valid one.
 */
public class NetstatResponse @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP) constructor(
    public val code: Int,
    public val headers: Map<String, List<String>>,
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyRef: String? = null,
    public val bodySize: Long = 0L,
    public val bodyPreview: String? = null,
    public val contentType: String? = null,
    public val durationMs: Long,
    /** The body was longer than `maxBodySize`; what is stored is its start. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyTruncated: Boolean = false,
    /** How long a truncated body was, when that is known. */
    @get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    public val bodyFullSize: Long? = null,
) {
    public companion object {
        @JvmStatic
        public fun fromBody(
            code: Int,
            headers: Map<String, List<String>> = emptyMap(),
            body: ByteArray? = null,
            contentType: String? = null,
            durationMs: Long = 0L,
        ): NetstatResponse {
            val stored = storeBody(body)
            return NetstatResponse(
                code = code,
                headers = headers,
                bodyRef = stored.ref,
                bodySize = stored.size,
                bodyPreview = stored.preview,
                contentType = contentType,
                durationMs = durationMs,
                bodyTruncated = stored.fullSize != null,
                bodyFullSize = stored.fullSize,
            )
        }
    }
}
