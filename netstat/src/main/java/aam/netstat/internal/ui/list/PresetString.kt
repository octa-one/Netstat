package aam.netstat.internal.ui.list

import java.io.ByteArrayOutputStream

/**
 * The shareable text form of a filter preset (designs 3n / 3o / 3p):
 *
 * ```
 * netstat:1;name=Checkout+debugging;method=POST;status=4xx,5xx;tag=checkout;dur>500ms;host=api.example.com
 * ```
 *
 * Readable on purpose. A preset is something one developer tells another ("look at the checkout
 * 5xxs"), so it has to survive a chat message, a ticket description and a hand edit — which rules
 * out base64 or JSON-in-a-URL. Everything after the `netstat:<version>` header is a `;`-separated
 * list of `key=value` clauses, with `>` / `<` for the two threshold keys. A key that can hold more
 * than one value enumerates them inside one clause, comma-separated — `status=4xx,5xx`,
 * `tag=checkout,write` — so a hand edit never has to know which keys repeat and which enumerate.
 * Repeating a key is still read (that is what older strings look like); a comma inside a value is
 * encoded, so it stays part of the value.
 *
 * Reading is deliberately lenient in one direction only: a **value** that cannot be understood is
 * an error and blocks the import, because guessing would apply a filter the author did not write;
 * an **unknown key** is only a warning and is dropped, because that is what a preset from a newer
 * build looks like and the rest of it is still useful.
 *
 * Only the fields a preset can hold are covered, which is exactly the set [FilterStateJson]
 * persists: the connection scope, the message filters and the free-text query all
 * belong to one capture session and mean nothing in someone else's app.
 */

private const val PRESET_SCHEME = "netstat"

/** The format this build writes and fully understands. */
private const val PRESET_VERSION = 1

/** What one clause of a preset string turned into, or why it did not. */
internal data class PresetProblem(
    val severity: Severity,
    /** Chip text under "Rejected · ignored" — `status: 2xxx`. */
    val label: String,
    /** The sentence shown under the field. */
    val message: String,
    /** Where to underline in the source string. */
    val span: IntRange,
) {
    enum class Severity {
        /** A value we cannot honour. Importing would apply something other than what was written. */
        Error,

        /** Understood enough to drop: an unknown key, a future format version. */
        Warning,
    }
}

/**
 * A parsed preset string: what it would apply, and everything that stood in the way.
 *
 * @param applied chip labels for the clauses that survived — `method: POST`, `duration > 500 ms`.
 */
internal data class PresetImport(
    val name: String?,
    val filter: FilterState,
    val applied: List<String>,
    val problems: List<PresetProblem>,
) {
    val errors: List<PresetProblem> get() = problems.filter { it.severity == PresetProblem.Severity.Error }
    val warnings: List<PresetProblem> get() = problems.filter { it.severity == PresetProblem.Severity.Warning }

    /** 3p: a bad value stops the import; an unknown key only warns, so this stays true. */
    val isApplicable: Boolean get() = errors.isEmpty() && applied.isNotEmpty()
}

// --- Writing ---

/**
 * The preset as its shareable string. Fields a preset cannot carry (scope, frame filters, the
 * search query) are not written — [FilterPresets] does not store them either, so a saved preset
 * never has any. Mutes are carried: they name a connection by host + path and a message by its
 * label, both of which mean the same thing in the next session, unlike a scope's row id.
 */
internal fun FilterState.toPresetString(name: String? = null): String = buildString {
    append(PRESET_SCHEME).append(':').append(PRESET_VERSION)
    name?.takeIf { it.isNotBlank() }?.let { clause("name", '=', it) }
    setValues(kinds)?.let { clause("protocol", '=', it, encode = false) }
    setValues(methods)?.let { clause("method", '=', it, encode = false) }
    statusValues(this@toPresetString)?.let { clause("status", '=', it, encode = false) }
    setValues(operationNames)?.let { clause("op", '=', it, encode = false) }
    host?.let { clause("host", '=', it) }
    pathContains?.let { clause("path", '=', it) }
    setValues(contentTypes)?.let { clause("type", '=', it, encode = false) }
    minDuration?.let { clause("dur", '>', formatDurationValue(it), encode = false) }
    maxDuration?.let { clause("dur", '<', formatDurationValue(it), encode = false) }
    minSize?.let { clause("size", '>', formatSizeValue(it), encode = false) }
    maxSize?.let { clause("size", '<', formatSizeValue(it), encode = false) }
    setValues(includeTags)?.let { clause("tag", '=', it, encode = false) }
    setValues(excludeTags)?.let { clause("-tag", '=', it, encode = false) }
    setValues(mutedConnections)?.let { clause("-conn", '=', it, encode = false) }
    setValues(mutedMessages)?.let { clause("-msg", '=', it, encode = false) }
    setValues(mutedNames)?.let { clause("-name", '=', it, encode = false) }
}

/**
 * `checkout,write` — every value of one key in a single clause, the way `status` writes its buckets.
 *
 * Both forms read the same, since every multi-value key splits its value on commas, and the writer
 * used to emit a clause per value. One convention for every multi-value key is the point: a format
 * meant to be hand-edited should not need to be told which keys repeat and which enumerate.
 *
 * Each value is encoded before the join rather than after, so one with a comma in it comes back as
 * one value (`%2C`) instead of splitting into two.
 */
private fun setValues(values: Set<String>): String? =
    values.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",") { encodeValue(it) }

private fun StringBuilder.clause(key: String, op: Char, value: String, encode: Boolean = true) {
    append(';').append(key).append(op).append(if (encode) encodeValue(value) else value)
}

/**
 * `4xx,5xx` — the buckets, plus the exact code or range when one is set.
 *
 * A range is never abbreviated to its `Nxx` form even when it lines up with one: the buckets and
 * the numeric range are different filter fields, so writing `200-299` as `2xx` would read back as
 * the other one. The query would agree; the preset would no longer be the preset that was shared.
 */
private fun statusValues(filter: FilterState): String? {
    val values = mutableListOf<String>()
    values += filter.statusBuckets.sorted()
    filter.statusCodeRange?.let { range ->
        values += if (range.first == range.last) range.first.toString() else "${range.first}-${range.last}"
    }
    return values.takeIf { it.isNotEmpty() }?.joinToString(",")
}

// --- Reading ---

/**
 * Reads a preset written in `NetstatConfig`, where the `netstat:1;` header may be left off.
 *
 * The header earns its place on a string travelling through a chat window — it says what the line
 * is and which format it was written in. In a config file both are already known, and requiring it
 * would be ceremony that only ever produces typos.
 */
internal fun parseConfiguredPreset(raw: String): PresetImport {
    val text = raw.trim()
    val headed = if (text.startsWith("$PRESET_SCHEME:", ignoreCase = true)) {
        text
    } else {
        "$PRESET_SCHEME:$PRESET_VERSION;$text"
    }
    return parsePresetString(headed)
}

internal fun parsePresetString(raw: String): PresetImport {
    val builder = PresetBuilder()
    val segments = splitClauses(raw)
    val header = segments.firstOrNull()
    if (header == null || !readHeader(header, builder)) {
        return PresetImport(
            name = null,
            filter = FilterState(),
            applied = emptyList(),
            problems = builder.problems.ifEmpty {
                listOf(
                    PresetProblem(
                        severity = PresetProblem.Severity.Error,
                        label = "not a preset",
                        message = "This is not a Netstat preset. A preset string starts with " +
                            "“$PRESET_SCHEME:$PRESET_VERSION;”.",
                        span = raw.indices,
                    ),
                )
            },
        )
    }

    segments.drop(1).filter { it.text.isNotBlank() }.forEach { readClause(it, builder) }
    builder.resolveErrors()
    return PresetImport(builder.name, builder.filter, builder.applied, builder.problems)
}

/** A `;`-delimited piece of the source, trimmed but still knowing where it came from. */
private data class Segment(val text: String, val start: Int) {
    val span: IntRange get() = start until (start + text.length).coerceAtLeast(start + 1)
}

private fun splitClauses(raw: String): List<Segment> {
    val out = mutableListOf<Segment>()
    var i = 0
    while (i <= raw.length) {
        val next = raw.indexOf(';', i).takeIf { it >= 0 } ?: raw.length
        val piece = raw.substring(i, next)
        val leading = piece.indexOfFirst { !it.isWhitespace() }
        if (leading < 0) {
            out += Segment("", i)
        } else {
            val trailing = piece.indexOfLast { !it.isWhitespace() }
            out += Segment(piece.substring(leading, trailing + 1), i + leading)
        }
        i = next + 1
    }
    return out
}

/** True when the string is a preset at all; a newer format version is a warning, not a stop. */
private fun readHeader(header: Segment, builder: PresetBuilder): Boolean {
    val text = header.text
    val colon = text.indexOf(':')
    if (colon < 0 || !text.regionMatches(0, PRESET_SCHEME, 0, colon, ignoreCase = true)) return false
    val version = text.substring(colon + 1).trim().toIntOrNull() ?: return false
    if (version > PRESET_VERSION) {
        builder.warn(
            label = text,
            message = "This preset uses format $version, and this build understands " +
                "$PRESET_VERSION. Anything it does not recognise is ignored.",
            span = header.span,
        )
    }
    return true
}

private fun readClause(segment: Segment, builder: PresetBuilder) {
    val text = segment.text
    val opIndex = text.indexOfFirst { it == '=' || it == '>' || it == '<' }
    if (opIndex <= 0) {
        builder.error(
            label = text,
            message = "“$text” is not a filter clause. Each one reads key=value, " +
                "for example method=POST.",
            span = segment.span,
        )
        return
    }
    // Dispatch is case-insensitive, but an unknown key is quoted back exactly as it was written —
    // that string is what the author has to search for in the newer build's docs.
    val rawKey = text.substring(0, opIndex).trim()
    val key = rawKey.lowercase()
    val op = text[opIndex]
    val rawValue = text.substring(opIndex + 1).trim()
    val valueStart = segment.start + opIndex + 1
    val valueSpan = if (rawValue.isEmpty()) segment.span else valueStart until (valueStart + rawValue.length)
    val clause = Clause(key, op, rawValue, segment.span, valueSpan)

    if (rawValue.isEmpty()) {
        builder.error(key, "$key has no value.", segment.span)
        return
    }
    when (key) {
        "name" -> clause.requireEquals(builder) { builder.name = decodeValue(it) }
        "protocol", "kind" -> clause.requireEquals(builder) { readProtocol(clause, builder) }
        "method" -> clause.requireEquals(builder) { readMethod(clause, builder) }
        "status" -> clause.requireEquals(builder) { readStatus(clause, builder) }
        "op", "operation" -> clause.requireEquals(builder) { value ->
            eachValue(value) { name, _ ->
                val decoded = decodeValue(name)
                builder.apply("operation: $decoded") { copy(operationNames = operationNames + decoded) }
            }
        }
        "host" -> clause.requireEquals(builder) { value ->
            val host = decodeValue(value)
            builder.apply("host: $host") { copy(host = host) }
        }
        "path" -> clause.requireEquals(builder) { value ->
            val path = decodeValue(value)
            builder.apply("path: $path") { copy(pathContains = path) }
        }
        "type" -> clause.requireEquals(builder) { value ->
            eachValue(value) { type, _ ->
                val decoded = decodeValue(type)
                builder.apply("type: $decoded") { copy(contentTypes = contentTypes + decoded) }
            }
        }
        "error", "errors" -> clause.requireEquals(builder) { readError(clause, builder) }
        "tag" -> clause.requireEquals(builder) { value ->
            eachValue(value) { tag, _ ->
                val decoded = decodeValue(tag)
                builder.apply("tag: $decoded") { copy(includeTags = includeTags + decoded) }
            }
        }
        "-tag" -> clause.requireEquals(builder) { value ->
            eachValue(value) { tag, _ ->
                val decoded = decodeValue(tag)
                builder.apply("-tag: $decoded") { copy(excludeTags = excludeTags + decoded) }
            }
        }
        // Not `-type`: `type` is the content type, and `type=json;-type=ka` would read as a
        // contradiction.
        "-conn" -> clause.requireEquals(builder) { value ->
            eachValue(value) { key, _ ->
                val decoded = decodeValue(key)
                builder.apply("-conn: ${connectionDisplay(decoded)}") { copy(mutedConnections = mutedConnections + decoded) }
            }
        }
        "-msg" -> clause.requireEquals(builder) { value ->
            eachValue(value) { label, _ ->
                val decoded = decodeValue(label)
                builder.apply("-msg: $decoded") { copy(mutedMessages = mutedMessages + decoded) }
            }
        }
        "-name" -> clause.requireEquals(builder) { value ->
            eachValue(value) { name, _ ->
                val decoded = decodeValue(name)
                builder.apply("-name: $decoded") { copy(mutedNames = mutedNames + decoded) }
            }
        }
        "dur", "duration" -> clause.requireThreshold(builder) { readDuration(clause, builder) }
        "size" -> clause.requireThreshold(builder) { readSize(clause, builder) }
        else -> builder.warn(
            label = "$rawKey: ${decodeValue(clause.rawValue)}",
            message = "$rawKey is unknown in this version and will be ignored — the preset was " +
                "probably written by a newer build.",
            span = segment.span,
        )
    }
}

private data class Clause(
    val key: String,
    val op: Char,
    val rawValue: String,
    val span: IntRange,
    val valueSpan: IntRange,
) {
    /** Where one piece of a comma-separated value sits in the source; [offset] is from [eachValue]. */
    fun spanOf(piece: String, offset: Int): IntRange =
        (valueSpan.first + offset) until (valueSpan.first + offset + piece.length)
}

/** Most keys take `=`; using a threshold operator on one is a typo worth naming. */
private inline fun Clause.requireEquals(builder: PresetBuilder, read: (String) -> Unit) {
    if (op != '=') {
        builder.error("$key$op$rawValue", "$key is not a threshold — write $key=$rawValue.", span)
        return
    }
    read(rawValue)
}

private inline fun Clause.requireThreshold(builder: PresetBuilder, read: () -> Unit) {
    if (op == '=') {
        builder.error(
            label = "$key=$rawValue",
            message = "$key is a threshold — write $key>$rawValue or $key<$rawValue.",
            span = span,
        )
        return
    }
    read()
}

/**
 * `graphql` / `graphql-ws` name an application kind; anything else names a connection's
 * protocol — `websocket`, or whatever a host reported through `openConnection` (`mqtt`,
 * `socket.io`). `openConnection` only trims and lower-cases what it is given, so the value is read the
 * same way and anything non-blank is accepted: a protocol the list can show must survive a preset's
 * round trip (`grpc/stream` is written percent-encoded).
 */

private fun readProtocol(clause: Clause, builder: PresetBuilder) {
    eachValue(clause.rawValue) { raw, offset ->
        val value = decodeValue(raw).trim().lowercase()
        if (value.isEmpty()) {
            builder.error(
                label = "protocol: $raw",
                message = "protocol=$raw names no protocol. " +
                    "Expected graphql, websocket, or a connection's protocol such as mqtt.",
                span = clause.spanOf(raw, offset),
            )
        } else {
            builder.apply(value) { copy(kinds = kinds + value) }
        }
    }
}

private val METHOD_RE = Regex("[A-Za-z]{1,12}")

private fun readMethod(clause: Clause, builder: PresetBuilder) {
    eachValue(clause.rawValue) { raw, offset ->
        val value = raw.uppercase()
        if (METHOD_RE.matches(value)) {
            builder.apply("method: $value") { copy(methods = methods + value) }
        } else {
            builder.error(
                label = "method: $raw",
                message = "method=$raw is not an HTTP method.",
                span = clause.spanOf(raw, offset),
            )
        }
    }
}

private val EXACT_STATUS_RE = Regex("[1-5][0-9]{2}")
private val STATUS_RANGE_RE = Regex("([1-5][0-9]{2})-([1-5][0-9]{2})")

/**
 * `4xx,5xx` / `500` / `1xx` / `400-499`.
 *
 * The buckets and the numeric range are separate filter fields combined with AND, so a string
 * naming both would quietly match nothing. Naming one exact code or one range is allowed; naming a
 * second — or mixing one with buckets — is refused with that reason rather than imported empty.
 */
private fun readStatus(clause: Clause, builder: PresetBuilder) {
    val buckets = mutableListOf<Pair<String, IntRange>>() // bucket, span
    val ranges = mutableListOf<Triple<String, IntRange, IntRange>>() // label, span, code range

    eachValue(clause.rawValue) { value, offset ->
        val span = clause.spanOf(value, offset)
        val lower = value.lowercase()
        when {
            lower in STATUS_BUCKETS || lower == "failed" -> buckets += lower to span
            lower == "1xx" -> ranges += Triple(lower, span, 100..199)
            EXACT_STATUS_RE.matches(lower) -> ranges += Triple(lower, span, lower.toInt()..lower.toInt())
            STATUS_RANGE_RE.matchEntire(lower) != null -> {
                val m = STATUS_RANGE_RE.matchEntire(lower)!!
                ranges += Triple(lower, span, m.groupValues[1].toInt()..m.groupValues[2].toInt())
            }
            else -> builder.error(
                label = "status: $value",
                message = "status=$value is not a status class. Expected 1xx–5xx, an exact code, " +
                    "a range like 400-499, or failed.",
                span = span,
            )
        }
    }

    // statusBuckets and statusCodeRange are ANDed by the query, so naming both — or two ranges —
    // would import as a filter that can never match. Say that instead of applying it.
    //
    // What is consulted is the filter as it stands, not this clause on its own: `status` may be
    // written more than once, and `status=4xx;status=200-204` splits the contradiction across two
    // clauses that each look innocent. Read one clause at a time, that string used to import as the
    // empty filter the single-clause form is refused for.
    buckets.forEach { (bucket, span) ->
        if (builder.filter.statusCodeRange != null) {
            builder.refuseStatus(bucket, span)
        } else {
            builder.apply("status: $bucket") { copy(statusBuckets = statusBuckets + bucket) }
        }
    }
    ranges.forEach { (label, span, range) ->
        val statusTaken =
            builder.filter.statusBuckets.isNotEmpty() || builder.filter.statusCodeRange != null
        if (statusTaken) {
            builder.refuseStatus(label, span)
        } else {
            builder.apply("status: $label") { copy(statusCodeRange = range) }
        }
    }
}

private fun PresetBuilder.refuseStatus(label: String, span: IntRange) = error(
    label = "status: $label",
    message = "status=$label can only be used on its own — combined with another status value it " +
        "would match nothing.",
    span = span,
)

/** The buckets [FilterState.statusBuckets] is understood to hold; `1xx` is a range, not a bucket. */
private val STATUS_BUCKETS = setOf("2xx", "3xx", "4xx", "5xx")

private val TRUE_VALUES = setOf("true", "yes", "1", "only")
private val FALSE_VALUES = setOf("false", "no", "0", "none")

/**
 * `error=true` is short for `status=4xx,5xx,failed`, and is never written. It narrows whatever
 * status the string asks for, so it waits until every clause is read ([PresetBuilder.resolveErrors]).
 */
private fun readError(clause: Clause, builder: PresetBuilder) {
    when (clause.rawValue.lowercase()) {
        in TRUE_VALUES -> builder.errors = true to clause.span
        in FALSE_VALUES -> builder.errors = false to clause.span
        else -> builder.error(
            label = "error: ${clause.rawValue}",
            message = "error=${clause.rawValue} is not true or false.",
            span = clause.valueSpan,
        )
    }
}

private val DURATION_RE = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(ms|s)?", RegexOption.IGNORE_CASE)

private fun readDuration(clause: Clause, builder: PresetBuilder) {
    val match = DURATION_RE.matchEntire(clause.rawValue)
    if (match == null) {
        builder.error(
            label = "duration: ${clause.rawValue}",
            message = "dur${clause.op}${clause.rawValue} is not a duration. Expected 500ms or 1.2s.",
            span = clause.valueSpan,
        )
        return
    }
    val amount = match.groupValues[1].toDouble()
    val ms = when (match.groupValues[2].lowercase()) {
        "s" -> (amount * 1000).toLong()
        else -> amount.toLong()
    }
    val label = "duration ${clause.op} ${humanDuration(ms)}"
    if (clause.op == '>') builder.apply(label) { copy(minDuration = ms) }
    else builder.apply(label) { copy(maxDuration = ms) }
}

private val SIZE_RE = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(b|kb|mb)?", RegexOption.IGNORE_CASE)

private fun readSize(clause: Clause, builder: PresetBuilder) {
    val match = SIZE_RE.matchEntire(clause.rawValue)
    if (match == null) {
        builder.error(
            label = "size: ${clause.rawValue}",
            message = "size${clause.op}${clause.rawValue} is not a size. Expected 512b, 10kb or 1mb.",
            span = clause.valueSpan,
        )
        return
    }
    val amount = match.groupValues[1].toDouble()
    val bytes = when (match.groupValues[2].lowercase()) {
        "kb" -> (amount * 1024).toLong()
        "mb" -> (amount * 1024 * 1024).toLong()
        else -> amount.toLong()
    }
    val label = "size ${clause.op} ${humanSize(bytes)}"
    if (clause.op == '>') builder.apply(label) { copy(minSize = bytes) }
    else builder.apply(label) { copy(maxSize = bytes) }
}

/** Walks a comma-separated value, handing each piece its offset inside the whole value. */
private inline fun eachValue(value: String, block: (String, Int) -> Unit) {
    var i = 0
    while (i <= value.length) {
        val next = value.indexOf(',', i).takeIf { it >= 0 } ?: value.length
        val piece = value.substring(i, next)
        val leading = piece.indexOfFirst { !it.isWhitespace() }
        if (leading >= 0) {
            val trailing = piece.indexOfLast { !it.isWhitespace() }
            block(piece.substring(leading, trailing + 1), i + leading)
        }
        i = next + 1
    }
}

private class PresetBuilder {
    var name: String? = null
    var filter = FilterState()
    val applied = mutableListOf<String>()
    val problems = mutableListOf<PresetProblem>()

    /** What `error=` asked for, and where. */
    var errors: Pair<Boolean, IntRange>? = null

    fun resolveErrors() {
        val (only, span) = errors ?: return
        val narrowed = filter.narrowedToErrors(only)
        if (narrowed == null) {
            error("error: $only", "error=$only contradicts the status in this preset — together they would match nothing.", span)
        } else {
            apply(if (only) "errors only" else "no errors") { narrowed }
        }
    }

    fun apply(label: String, change: FilterState.() -> FilterState) {
        filter = filter.change()
        applied += label
    }

    fun error(label: String, message: String, span: IntRange) {
        problems += PresetProblem(PresetProblem.Severity.Error, label, message, span)
    }

    fun warn(label: String, message: String, span: IntRange) {
        problems += PresetProblem(PresetProblem.Severity.Warning, label, message, span)
    }
}

// --- Values ---

/** `500 ms` / `1.2 s` — what the chips say, as opposed to the `500ms` the string carries. */
private fun humanDuration(ms: Long): String =
    if (ms < 1000) "$ms ms" else "${trimZeros(ms / 1000.0)} s"

private fun humanSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${trimZeros(bytes / 1024.0 / 1024.0)} MB"
    bytes >= 1024 -> "${trimZeros(bytes / 1024.0)} KB"
    else -> "$bytes B"
}

private fun formatDurationValue(ms: Long): String =
    if (ms >= 1000 && ms % 1000 == 0L) "${ms / 1000}s" else "${ms}ms"

private fun formatSizeValue(bytes: Long): String = when {
    bytes >= 1024 * 1024 && bytes % (1024 * 1024) == 0L -> "${bytes / 1024 / 1024}mb"
    bytes >= 1024 && bytes % 1024 == 0L -> "${bytes / 1024}kb"
    else -> "${bytes}b"
}

private fun trimZeros(value: Double): String {
    val rounded = Math.round(value * 100) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

/**
 * Form encoding, so a value can hold the delimiters without ending the clause. `+` for a space
 * keeps `name=Checkout+debugging` readable, which is the point of the whole format.
 */
private fun encodeValue(raw: String): String = buildString {
    for (byte in raw.toByteArray(Charsets.UTF_8)) {
        val code = byte.toInt() and 0xFF
        val c = code.toChar()
        when {
            c == ' ' -> append('+')
            code < 128 && (c.isLetterOrDigit() || c in UNRESERVED) -> append(c)
            else -> append('%').append(HEX[code shr 4]).append(HEX[code and 0x0F])
        }
    }
}

private const val UNRESERVED = "-_.~/:*@!()"
private const val HEX = "0123456789ABCDEF"

/** Lenient by design: a stray `%` left by a hand edit stays a `%` instead of failing the import. */
private fun decodeValue(raw: String): String {
    if ('%' !in raw && '+' !in raw) return raw
    val out = ByteArrayOutputStream(raw.length)
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        when {
            c == '+' -> { out.write(' '.code); i++ }
            c == '%' && i + 2 < raw.length -> {
                val hex = raw.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex == null) {
                    out.write(c.code); i++
                } else {
                    out.write(hex); i += 3
                }
            }
            else -> {
                out.write(raw.substring(i, i + 1).toByteArray(Charsets.UTF_8))
                i++
            }
        }
    }
    return out.toString(Charsets.UTF_8.name())
}
