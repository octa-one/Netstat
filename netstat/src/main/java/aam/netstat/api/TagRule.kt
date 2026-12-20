package aam.netstat.api

/**
 * Tags a captured call when every condition given matches; a condition left `null` matches
 * anything. [pathPattern] is searched in the full URL, [method] is compared ignoring case,
 * [statusCodeRange] needs a response, and [predicate] sees the request and, once there is one, the
 * response — so a rule may be evaluated before the response exists, with `null`.
 *
 * ```
 * tagRules = listOf(
 *     TagRule("checkout", pathPattern = Regex("/checkout")),
 *     TagRule("server-error", statusCodeRange = 500..599),
 * )
 * ```
 */
public class TagRule(
    public val tag: String,
    public val pathPattern: Regex? = null,
    public val method: String? = null,
    public val statusCodeRange: IntRange? = null,
    public val predicate: ((NetstatRequest, NetstatResponse?) -> Boolean)? = null,
) {
    override fun toString(): String = "TagRule(tag=$tag)"
}
