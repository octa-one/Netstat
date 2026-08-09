package aam.netstat.internal.data.db

import aam.netstat.internal.util.NetstatJson
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Types

/**
 * One entry of a GraphQL response's `errors` array, flattened to what design 3f renders: the
 * message on its own line and the qualifiers as chips beneath it.
 */
@JsonClass(generateAdapter = true)
internal data class GraphQlErrorCapture(
    val message: String = "",
    /** `extensions.code`, e.g. "UNAUTHENTICATED" — the amber chip. */
    val code: String? = null,
    /** Dotted response path the error applies to, e.g. "signIn.user.email". */
    val path: String? = null,
    /** First entry of `locations`, pre-formatted as "line 2 : col 3". */
    val location: String? = null,
)

/**
 * JSON codec for the `http_responses.gqlErrors` column, mirroring how [PinningSerializer] handles
 * the pinning column.
 */
internal object GraphQlErrorSerializer {

    private val adapter: JsonAdapter<List<GraphQlErrorCapture>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        NetstatJson.moshi.adapter(
            Types.newParameterizedType(List::class.java, GraphQlErrorCapture::class.java)
        )
    }

    fun serialize(errors: List<GraphQlErrorCapture>): String = adapter.toJson(errors)

    /** Empty for a null column or unreadable JSON — never a fabricated error. */
    fun parse(json: String?): List<GraphQlErrorCapture> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { adapter.fromJson(json) }.getOrNull().orEmpty()
    }
}
