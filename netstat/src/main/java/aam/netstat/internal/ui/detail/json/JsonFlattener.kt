package aam.netstat.internal.ui.detail.json

import aam.netstat.internal.ui.theme.CodeSyntax
import aam.netstat.internal.ui.theme.NetstatColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle

internal data class SyntaxColors(
    val key: Color,
    val string: Color,
    val number: Color,
    val boolean_: Color,
    val null_: Color,
    val brace: Color,
    /** Faint colour for the collapsed-node summary ("… N more items"). */
    val muted: Color,
) {
    companion object {
        /** The design's JSON sample palette, straight off the [CodeSyntax] tokens. */
        val Light = SyntaxColors(
            key = CodeSyntax.Key,
            string = CodeSyntax.StringVal,
            number = CodeSyntax.Number,
            boolean_ = CodeSyntax.Bool,
            null_ = CodeSyntax.NullVal,
            brace = CodeSyntax.Punct,
            muted = NetstatColors.TextFaint,
        )
        val Dark = SyntaxColors(
            key = Color(0xFFCE93D8),
            string = Color(0xFFA5D6A7),
            number = Color(0xFF90CAF9),
            boolean_ = Color(0xFFFFCC80),
            null_ = Color(0xFFBDBDBD),
            brace = Color(0xFFE0E0E0),
            muted = NetstatColors.TextFaint,
        )
    }
}

/**
 * Walks the tree into the ordered list of lines the viewer shows.
 *
 * Cheap on purpose: it allocates a descriptor and one path string per line and touches no text, so
 * the full re-walk that every expand / collapse triggers stays proportional to the line count
 * rather than to the size of the document's text.
 */
internal fun flattenJson(node: JsonNode, collapsed: Set<String>): List<JsonLine> {
    val lines = mutableListOf<JsonLine>()
    emitValue(key = null, node = node, depth = 0, path = "$", collapsed = collapsed, lines = lines, trailingComma = false)
    return lines
}

/** Emits the line(s) for a value: a container opens and closes, a primitive is one line. */
private fun emitValue(
    key: String?,
    node: JsonNode,
    depth: Int,
    path: String,
    collapsed: Set<String>,
    lines: MutableList<JsonLine>,
    trailingComma: Boolean,
) {
    val children: List<Pair<String, JsonNode>>? = when (node) {
        is JsonNode.ObjectNode -> node.entries
        is JsonNode.ArrayNode -> node.elements.mapIndexed { i, e -> i.toString() to e }
        else -> null
    }
    if (children == null) {
        lines += JsonLine(
            depth = depth,
            path = path,
            kind = JsonLine.Kind.Value,
            key = key,
            value = node,
            trailingComma = trailingComma,
        )
        return
    }

    val isObject = node is JsonNode.ObjectNode
    if (path in collapsed) {
        lines += JsonLine(
            depth = depth,
            path = path,
            kind = JsonLine.Kind.Collapsed,
            key = key,
            childCount = children.size,
            trailingComma = trailingComma,
            isObject = isObject,
        )
        return
    }

    lines += JsonLine(
        depth = depth,
        path = path,
        kind = JsonLine.Kind.Open,
        key = key,
        childCount = children.size,
        isObject = isObject,
    )
    children.forEachIndexed { i, (childKey, childValue) ->
        val comma = i < children.size - 1
        val childPath = if (isObject) "$path.$childKey" else "$path[$i]"
        emitValue(if (isObject) childKey else null, childValue, depth + 1, childPath, collapsed, lines, comma)
    }
    lines += JsonLine(
        depth = depth,
        path = path,
        kind = JsonLine.Kind.Close,
        trailingComma = trailingComma,
        isObject = isObject,
    )
}

/** What a token of a line is, so the same description can be coloured or left plain. */
private enum class Role { Key, Punct, Str, Number, Bool, Null, Muted }

/** Strings longer than this are clipped in the tree view; the whole value is on the Raw tab. */
private const val MAX_STRING_CHARS = 500

/**
 * The line's pieces, in order. One description feeds both the coloured rendering and the plain text
 * search reads, so the two can never disagree about what a line says.
 */
private fun JsonLine.tokens(): List<Pair<String, Role>> = buildList {
    key?.let {
        add("\"$it\"" to Role.Key)
        add(": " to Role.Punct)
    }
    val open = if (isObject) "{" else "["
    val close = if (isObject) "}" else "]"
    when (kind) {
        JsonLine.Kind.Value -> add(valueToken(value))
        JsonLine.Kind.Open -> add(open to Role.Punct)
        JsonLine.Kind.Collapsed -> {
            add("$open " to Role.Punct)
            add("… $childCount more items" to Role.Muted)
            add(" $close" to Role.Punct)
        }
        JsonLine.Kind.Close -> add(close to Role.Punct)
    }
    if (trailingComma) add("," to Role.Punct)
}

private fun valueToken(node: JsonNode?): Pair<String, Role> = when (node) {
    is JsonNode.StringNode -> {
        val escaped = node.value.replace("\\", "\\\\").replace("\"", "\\\"")
        val display = if (escaped.length > MAX_STRING_CHARS) escaped.take(MAX_STRING_CHARS) + "..." else escaped
        "\"$display\"" to Role.Str
    }
    // The lexeme, not a re-formatted number — see JsonNode.NumberNode.
    is JsonNode.NumberNode -> node.raw to Role.Number
    is JsonNode.BooleanNode -> node.value.toString() to Role.Bool
    JsonNode.NullNode -> "null" to Role.Null
    else -> "" to Role.Punct
}

/** The line as the list draws it. Called for visible rows only. */
internal fun JsonLine.render(c: SyntaxColors): AnnotatedString = buildAnnotatedString {
    tokens().forEach { (text, role) ->
        val color = when (role) {
            Role.Key -> c.key
            Role.Punct -> c.brace
            Role.Str -> c.string
            Role.Number -> c.number
            Role.Bool -> c.boolean_
            Role.Null -> c.null_
            Role.Muted -> c.muted
        }
        pushStyle(
            if (role == Role.Muted) SpanStyle(color = color, fontStyle = FontStyle.Italic)
            else SpanStyle(color = color),
        )
        append(text)
        pop()
    }
}

/**
 * The line as search reads it. Built on demand and thrown away: a query touches every line, but
 * nothing it produces is retained, which is the difference between a transient pass and a second
 * copy of the document living on the heap.
 */
internal fun JsonLine.plainText(): String = tokens().joinToString("") { it.first }
