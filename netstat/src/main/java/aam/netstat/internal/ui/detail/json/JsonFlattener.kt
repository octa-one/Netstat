package aam.netstat.internal.ui.detail.json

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
        // Matches the Netstat.dc.html JSON sample palette.
        val Light = SyntaxColors(
            key = Color(0xFF1652C9),
            string = Color(0xFF0F7B3D),
            number = Color(0xFFB3541E),
            boolean_ = Color(0xFF7B3FB5),
            null_ = Color(0xFFB3541E),
            brace = Color(0xFF5A5D66),
            muted = Color(0xFF9599A2),
        )
        val Dark = SyntaxColors(
            key = Color(0xFFCE93D8),
            string = Color(0xFFA5D6A7),
            number = Color(0xFF90CAF9),
            boolean_ = Color(0xFFFFCC80),
            null_ = Color(0xFFBDBDBD),
            brace = Color(0xFFE0E0E0),
            muted = Color(0xFF9599A2),
        )
    }
}

internal fun flattenJson(
    node: JsonNode,
    collapsed: Set<String>,
    colors: SyntaxColors = SyntaxColors.Light,
): List<JsonLine> {
    val lines = mutableListOf<JsonLine>()
    emitValue(key = null, node = node, depth = 0, path = "$", id = "root", collapsed = collapsed, c = colors, lines = lines, trailingComma = false)
    return lines
}

/**
 * Emits one or more [JsonLine]s for a value. A keyed object/array renders its opener
 * on a single line (`▾ "data": {`); primitives render inline as `"key": value`.
 */
private fun emitValue(
    key: String?,
    node: JsonNode,
    depth: Int,
    path: String,
    id: String,
    collapsed: Set<String>,
    c: SyntaxColors,
    lines: MutableList<JsonLine>,
    trailingComma: Boolean,
) {
    when (node) {
        is JsonNode.ObjectNode -> emitContainer(key, node.entries.map { it.first to it.second }, isObject = true, depth, path, id, collapsed, c, lines, trailingComma)
        is JsonNode.ArrayNode -> emitContainer(key, node.elements.mapIndexed { i, e -> i.toString() to e }, isObject = false, depth, path, id, collapsed, c, lines, trailingComma)
        else -> {
            lines.add(
                JsonLine(
                    depth = depth,
                    text = buildAnnotatedString {
                        if (key != null) { colored("\"$key\"", c.key); colored(": ", c.brace) }
                        appendValue(node, c)
                        if (trailingComma) colored(",", c.brace)
                    },
                    path = path,
                    nodeId = id,
                    isCollapsible = false,
                    childCount = null,
                ),
            )
        }
    }
}

private fun emitContainer(
    key: String?,
    children: List<Pair<String, JsonNode>>,
    isObject: Boolean,
    depth: Int,
    path: String,
    id: String,
    collapsed: Set<String>,
    c: SyntaxColors,
    lines: MutableList<JsonLine>,
    trailingComma: Boolean,
) {
    val open = if (isObject) "{" else "["
    val close = if (isObject) "}" else "]"
    val count = children.size
    val isCollapsed = id in collapsed

    if (isCollapsed) {
        // Single collapsed line: `▾/▸ "key": { … N more items }`
        lines.add(
            JsonLine(
                depth = depth,
                text = buildAnnotatedString {
                    if (key != null) { colored("\"$key\"", c.key); colored(": ", c.brace) }
                    colored("$open ", c.brace)
                    coloredItalic("… $count more items", c.muted)
                    colored(" $close", c.brace)
                    if (trailingComma) colored(",", c.brace)
                },
                path = path,
                nodeId = id,
                isCollapsible = true,
                childCount = count,
            ),
        )
        return
    }

    // Opener line: `"key": {`
    lines.add(
        JsonLine(
            depth = depth,
            text = buildAnnotatedString {
                if (key != null) { colored("\"$key\"", c.key); colored(": ", c.brace) }
                colored(open, c.brace)
            },
            path = path,
            nodeId = id,
            isCollapsible = true,
            childCount = count,
        ),
    )

    children.forEachIndexed { i, (childKey, childValue) ->
        val comma = i < count - 1
        if (isObject) {
            emitValue(childKey, childValue, depth + 1, "$path.$childKey", "$id.$childKey", collapsed, c, lines, comma)
        } else {
            emitValue(null, childValue, depth + 1, "$path[$i]", "$id[$i]", collapsed, c, lines, comma)
        }
    }

    // Closing line: `}` (+ trailing comma of the parent container)
    lines.add(
        JsonLine(
            depth = depth,
            text = buildAnnotatedString {
                colored(close, c.brace)
                if (trailingComma) colored(",", c.brace)
            },
            path = path,
            nodeId = "$id.close",
            isCollapsible = false,
            childCount = null,
            isClosingBrace = true,
        ),
    )
}

private fun AnnotatedString.Builder.colored(text: String, color: Color) {
    pushStyle(SpanStyle(color = color))
    append(text)
    pop()
}

private fun AnnotatedString.Builder.coloredItalic(text: String, color: Color) {
    pushStyle(SpanStyle(color = color, fontStyle = FontStyle.Italic))
    append(text)
    pop()
}

private fun AnnotatedString.Builder.appendValue(node: JsonNode, c: SyntaxColors) {
    when (node) {
        is JsonNode.StringNode -> {
            val escaped = node.value.replace("\\", "\\\\").replace("\"", "\\\"")
            val display = if (escaped.length > 500) escaped.take(500) + "..." else escaped
            colored("\"$display\"", c.string)
        }
        is JsonNode.NumberNode -> colored(node.value.toString(), c.number)
        is JsonNode.BooleanNode -> colored(node.value.toString(), c.boolean_)
        is JsonNode.NullNode -> colored("null", c.null_)
        else -> {}
    }
}
