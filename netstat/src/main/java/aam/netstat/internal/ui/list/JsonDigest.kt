package aam.netstat.internal.ui.list

import android.annotation.SuppressLint
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonReader
import okio.Buffer
import okio.EOFException
import okio.IOException

/**
 * A JSON payload as a row says it: `bid 0.8435  ask 0.84359`, the names quiet and the values not, so
 * no punctuation is needed between them. One line of raw JSON is mostly its
 * opening — brackets, quotes, a `$schema` every message repeats — so rows that differ read alike.
 * Here wrappers with a single key are opened, a title or a message comes first, long ids, links and
 * nested values last ([rank]), and `$` keys are left out. It is a summary, not the payload: the message screen shows that as it came.
 *
 * Null for anything but one object or array with something in it: `[12:00] up` starts like JSON and
 * is not, and half of it would be worse than the line itself. A preview may be cut anywhere; then
 * what was read whole up to there is used, and a list that was cut is not counted.
 */
internal fun jsonDigest(payload: String?, maxChars: Int): RowPayload? =
    parse(payload)?.let { DigestWriter().apply { write(it) }.result(maxChars) }

/**
 * What the body of a failed response says went wrong, in its own words: `{"error":{"message":"…"}}`,
 * an OAuth `error_description`, a problem document's `detail`. Null when it has no such field.
 */
internal fun jsonErrorMessage(payload: String?): String? = parse(payload)?.let(::errorMessage)

private fun errorMessage(value: Any?): String? = when (value) {
    is Items -> value.list.firstOrNull().let { first -> (first as? String)?.let(::scalar) ?: errorMessage(first) }
    is Map<*, *> -> ERROR_MESSAGE_KEYS.firstNotNullOfOrNull { (value[it] as? String)?.takeIf(String::isNotBlank) }
        ?.let(::scalar)
        ?: ERROR_WRAPPERS.firstNotNullOfOrNull { errorMessage(value[it]) }
    else -> null
}

/** The most telling first: a sentence beats a code. */
private val ERROR_MESSAGE_KEYS =
    listOf("message", "detail", "error_description", "errorMessage", "description", "msg", "title", "error")
private val ERROR_WRAPPERS = listOf("error", "errors", "fault", "data")

/** An object as a map, an array as [Items], as far as it could be read; null for what is neither. */
private fun parse(payload: String?): Any? {
    // Read in composition, for each row that scrolls in: the few values a row has room for are near
    // the start, and reading a whole 8 KB preview took over a millisecond.
    val json = payload?.take(MAX_DIGEST_INPUT)
    val first = json?.firstOrNull { !it.isWhitespace() }
    if (first != '{' && first != '[') return null
    val root: Any = if (first == '{') LinkedHashMap<String, Any?>() else Items()
    val readable = when (read(json, root)) {
        Read.Whole, Read.Cut -> true
        // The reader calls a string that never ends a syntax error. Closing it tells a cut from one.
        Read.Broken -> read("$json\"", if (root is Items) Items() else LinkedHashMap<String, Any?>()) == Read.Cut
    }
    return root.takeIf { readable }
}

/** What an entry carried, as a row says it. [names]: the parts of [text] that are field names. */
internal class RowPayload(val text: String, val names: List<IntRange> = emptyList())

private const val MAX_DIGEST_INPUT = 2_048

private enum class Read { Whole, Cut, Broken }

private fun read(json: String, into: Any): Read = try {
    val reader = JsonReader.of(Buffer().writeUtf8(json))
    reader.fill(into)
    if (reader.peek() == JsonReader.Token.END_DOCUMENT) Read.Whole else Read.Broken
} catch (_: EOFException) {
    Read.Cut
} catch (_: IOException) {
    Read.Broken
} catch (_: JsonDataException) {
    // Nested past what the reader follows.
    Read.Broken
}

/** A JSON array; [whole] once its end was reached, and only then is its size a fact. */
private class Items(val list: MutableList<Any?> = mutableListOf(), var whole: Boolean = false)

/** Reads into [into] as it goes, so a failure halfway leaves everything before it. */
private fun JsonReader.fill(into: Any) {
    if (into is Items) {
        beginArray()
        while (hasNext()) value { into.list += it }
        endArray()
        into.whole = true
    } else {
        @Suppress("UNCHECKED_CAST")
        val map = into as MutableMap<String, Any?>
        beginObject()
        while (hasNext()) {
            val name = nextName()
            value { map[name] = it }
        }
        endObject()
    }
}

/** A container is handed over before it is read, for the same reason. */
@SuppressLint("CheckResult") // peek() below is called for what it throws
private fun JsonReader.value(put: (Any?) -> Unit) {
    when (peek()) {
        JsonReader.Token.BEGIN_OBJECT -> LinkedHashMap<String, Any?>().let { put(it); fill(it) }
        JsonReader.Token.BEGIN_ARRAY -> Items().let { put(it); fill(it) }
        JsonReader.Token.NULL -> put(nextNull<Any>())
        JsonReader.Token.BOOLEAN -> put(nextBoolean())
        // As text, a number keeps the digits it was sent with. What follows is looked at before it is
        // taken: a number at a cut may have lost digits, and this throws there.
        JsonReader.Token.NUMBER -> nextString().let { peek(); put(it) }
        else -> put(nextString())
    }
}

/** Writes the summary, keeping track of which parts of it are names. */
private class DigestWriter {
    private val text = StringBuilder()
    private val names = mutableListOf<IntRange>()

    fun write(value: Any?) {
        when (value) {
            is Map<*, *> -> writeObject(value)
            is Items -> when {
                // Rows of rows (a matrix, a batch) have no names to give; they read better as they are.
                value.list.isEmpty() || value.list.first() is Items -> Unit
                value.list.none { it.isNested() } -> text.append(value.list.joinToString(", ") { scalar(it) })
                else -> {
                    name(count(value))
                    write(value.list.first())
                }
            }
            else -> text.append(scalar(value))
        }
    }

    private fun writeObject(value: Map<*, *>) {
        val named = value.filterKeys { !it.toString().startsWith("$") }.ifEmpty { value }
        val only = named.entries.singleOrNull()
        val inner = only?.value
        if (inner is Map<*, *> && inner.isNotEmpty()) {
            // The one wrapper whose name matters more than what is in it.
            if (only.key == "error") text.append("error").append(FIELD_GAP)
            return writeObject(inner)
        }
        named.entries.sortedBy { rank(it.key.toString(), it.value) }.forEachIndexed { index, (key, field) ->
            if (index > 0) text.append(FIELD_GAP)
            name(key.toString())
            text.append(
                when (field) {
                    is Items -> count(field)
                    is Map<*, *> -> if (field.isEmpty()) "{}" else "{…}"
                    else -> scalar(field)
                }
            )
        }
    }

    /** A name stays on the line its value starts on. */
    private fun name(name: String) {
        names += text.length until text.length + name.length
        text.append(name).append(NO_BREAK_SPACE)
    }

    fun result(maxChars: Int): RowPayload? {
        val said = text.take(maxChars).trimEnd().toString().ifEmpty { return null }
        return RowPayload(said, names.filter { it.first < said.length }.map { it.first..minOf(it.last, said.lastIndex) })
    }
}

private const val FIELD_GAP = "  "
private const val NO_BREAK_SPACE = '\u00A0'

/**
 * Where a field goes among its siblings, which otherwise keep their order. Two rows of one connection
 * differ in every id and link, and nobody tells them apart by those.
 */
private fun rank(name: String, value: Any?): Int = when {
    value.isNested() -> 3
    value is String && ("://" in value || OPAQUE.matches(value)) -> 2
    value is String && name.lowercase() in TELLING_NAMES -> 0
    else -> 1
}

private val TELLING_NAMES = setOf("title", "name", "message", "text", "subject")

/** A long number, a UUID or a hash. A number is a string here too, with the digits it was sent with. */
private val OPAQUE = Regex("\\d{9,}|[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}|[0-9a-fA-F]{16,}")

private fun Any?.isNested(): Boolean = this is Map<*, *> || this is Items

private fun count(items: Items): String = when {
    !items.whole -> "[…]"
    items.list.size == 1 -> "1 item"
    else -> "${items.list.size} items"
}

private fun scalar(value: Any?): String =
    if (value is String) value.replace(WHITESPACE, " ").trim().ifEmpty { "\"\"" } else value.toString()

private val WHITESPACE = Regex("\\s+")
