package aam.netstat.api

data class TagRule(
    val tag: String,
    val pathPattern: Regex? = null,
    val method: String? = null,
    val statusCodeRange: IntRange? = null,
    val predicate: ((NetstatRequest, NetstatResponse?) -> Boolean)? = null,
)
