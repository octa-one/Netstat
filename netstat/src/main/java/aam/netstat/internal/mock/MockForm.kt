package aam.netstat.internal.mock

import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatSize

internal enum class MockAction(val label: String) { Respond("Respond"), Fail("Fail"), Delay("Only delay") }

/** A [MockRule] as it is typed: everything is text until [toRule] has read it. */
internal data class MockForm(
    val method: String? = null,
    val host: String = "",
    val path: String = "",
    val operation: String = "",
    val action: MockAction = MockAction.Respond,
    val code: String = "200",
    val headers: String = "Content-Type: application/json",
    val body: String = "",
    val failure: MockFailure = MockFailure.NoNetwork,
    val delay: String = "",
) {
    enum class Field { Host, Path, Code, Headers, Delay }

    /** What stops this from being saved, by the field to blame. */
    fun errors(): Map<Field, String> = buildMap {
        val host = host.trim()
        when {
            host.isEmpty() -> put(Field.Host, "Which host? * is any of them.")
            '/' in host || (':' in host && !host.startsWith("[")) ->
                put(Field.Host, "Only the host name, without https:// or a port.")
        }
        if ('?' in path) put(Field.Path, "Without the query: it is not compared.")
        if (action == MockAction.Respond) {
            if (code.trim().toIntOrNull() !in 200..599) put(Field.Code, "A status code from 200 to 599.")
            headerLines().firstOrNull { !HEADER.matches(it) }
                ?.let { put(Field.Headers, "Not a “Name: value” line: ${it.take(40)}") }
        }
        val delayMs = if (delay.isBlank()) 0L else delay.trim().toLongOrNull()
        when {
            delayMs == null || delayMs !in 0..MAX_DELAY_MS -> put(Field.Delay, "Milliseconds, up to $MAX_DELAY_MS.")
            action == MockAction.Delay && delayMs == 0L -> put(Field.Delay, "How long to hold the call?")
        }
    }

    /** Call only when there are no [errors]. */
    fun toRule(id: String, enabled: Boolean): MockRule = MockRule(
        id = id,
        enabled = enabled,
        method = method,
        host = host.trim(),
        path = path.trim().ifEmpty { null }?.let { if (it[0] == '/' || it[0] == '*') it else "/$it" },
        operation = operation.trim().ifEmpty { null },
        delayMs = delay.trim().toLongOrNull() ?: 0,
        failure = failure.id.takeIf { action == MockAction.Fail },
        code = code.trim().toIntOrNull().takeIf { action == MockAction.Respond },
        headers = if (action != MockAction.Respond) emptyMap() else headerLines()
            .map { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
            .groupBy({ it.first }, { it.second }),
        body = if (action == MockAction.Respond) body else "",
    )

    private fun headerLines(): List<String> = headers.lines().map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        const val MAX_DELAY_MS = 600_000L

        /** RFC 9110's token, then a value without control characters: what OkHttp takes. */
        val HEADER = Regex("""[!#$%&'*+.^_`|~0-9A-Za-z-]+\s*:[^\p{Cntrl}]*""")
    }
}

internal fun formOf(rule: MockRule): MockForm = MockForm(
    method = rule.method,
    host = rule.host,
    path = rule.path.orEmpty(),
    operation = rule.operation.orEmpty(),
    action = when {
        rule.code != null -> MockAction.Respond
        rule.failure != null -> MockAction.Fail
        else -> MockAction.Delay
    },
    code = (rule.code ?: 200).toString(),
    headers = headerText(rule.headers.flatMap { (name, values) -> values.map { name to it } }),
    body = rule.body,
    failure = MockFailure.of(rule.failure) ?: MockFailure.NoNetwork,
    delay = rule.delayMs.takeIf { it > 0 }?.toString().orEmpty(),
)

/** Headers that describe how the bytes travelled. A mock's body is sent plain and whole. */
private val TRANSFER_HEADERS = setOf("content-encoding", "content-length", "transfer-encoding")

/** Captured [headers] as a mock can repeat them; one stored as `**` has no value to repeat. */
internal fun repeatableHeaders(headers: List<Pair<String, String>>): List<Pair<String, String>> =
    headers.filter { (name, value) -> name.lowercase() !in TRANSFER_HEADERS && value != "**" }

internal fun headerText(headers: List<Pair<String, String>>): String =
    headers.joinToString("\n") { (name, value) -> "$name: $value" }

/** What the rule catches, in one line. */
internal fun MockRule.condition(): String =
    listOfNotNull(method, host + (path ?: if (host == "*") "" else "/*")).joinToString(" ")

/** What fills the slots of a rule's card: the call it catches, named as on the main list, and the answer. */
internal data class RuleLook(
    /** The method, "GQL" for a rule about one operation, or "ANY". */
    val type: String,
    /** What the call gets: a status code or a failure; null when the server still answers it. */
    val answer: String?,
    /** The answer's size and how long it is held. */
    val facts: String,
    val title: String,
    /** The host; a GraphQL rule's title does not say the path, so it is here. */
    val place: String,
)

internal fun MockRule.look(): RuleLook {
    val everyHost = host == "*"
    val hostWord = if (everyHost) "any host" else host
    return RuleLook(
        type = if (operation != null) "GQL" else method ?: "ANY",
        answer = code?.toString() ?: failure?.let { MockFailure.of(it)?.label ?: it },
        facts = listOfNotNull(
            body.takeIf { code != null && it.isNotEmpty() }?.let { formatSize(it.toByteArray().size.toLong()) },
            delayMs.takeIf { it > 0 }?.let { "after " + formatDuration(it) },
        ).joinToString(" · "),
        title = operation ?: path ?: if (everyHost) "Every call" else host,
        place = when {
            operation != null -> listOfNotNull(method, if (everyHost && path != null) "$path, $hostWord" else hostWord + path.orEmpty()).joinToString(" ")
            path != null -> hostWord
            everyHost -> hostWord
            else -> "any path"
        },
    )
}

/**
 * [json] with a line per field, for editing by hand. Only white space changes: parsing and writing it
 * back would respell its numbers, and the app under test would be sent something else.
 *
 * Text that is not one object or array is returned as it is: a body of one value per line (NDJSON,
 * whatever its content type says) is read by its line breaks.
 */
internal fun indentJson(json: String): String {
    val out = StringBuilder(json.length * 2)
    var depth = 0
    var inString = false
    var i = 0
    fun newLine() { out.append('\n'); repeat(depth) { out.append("  ") } }
    while (i < json.length) {
        val c = json[i]
        // Outside the one object or array: before it something else, or after it another value.
        if (depth == 0 && !c.isWhitespace() && (out.isNotEmpty() || c !in "{[")) return json
        when {
            inString -> {
                out.append(c)
                if (c == '\\' && i + 1 < json.length) out.append(json[++i]) else if (c == '"') inString = false
            }
            c == '"' -> { out.append(c); inString = true }
            c.isWhitespace() -> Unit
            c == '{' || c == '[' -> {
                val next = json.skipSpace(i + 1)
                if (next < json.length && (json[next] == '}' || json[next] == ']')) {
                    out.append(c).append(json[next])
                    i = next
                } else {
                    out.append(c); depth++; newLine()
                }
            }
            c == '}' || c == ']' -> { depth = (depth - 1).coerceAtLeast(0); newLine(); out.append(c) }
            c == ',' -> { out.append(c); newLine() }
            c == ':' -> out.append(": ")
            else -> out.append(c)
        }
        i++
    }
    return out.toString()
}

/** The first index from [from] that is not white space. */
private fun String.skipSpace(from: Int): Int {
    var i = from
    while (i < length && this[i].isWhitespace()) i++
    return i
}
