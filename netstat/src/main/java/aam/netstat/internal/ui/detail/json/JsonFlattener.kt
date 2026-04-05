package aam.netstat.internal.ui.detail.json

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

internal data class SyntaxColors(
    val key: Color,
    val string: Color,
    val number: Color,
    val boolean_: Color,
    val null_: Color,
    val brace: Color,
) {
    companion object {
        val Light = SyntaxColors(
            key = Color(0xFF9876AA),
            string = Color(0xFF6A8759),
            number = Color(0xFF6897BB),
            boolean_ = Color(0xFFCC7832),
            null_ = Color(0xFF808080),
            brace = Color(0xFF3C3F41),
        )
        val Dark = SyntaxColors(
            key = Color(0xFFCE93D8),
            string = Color(0xFFA5D6A7),
            number = Color(0xFF90CAF9),
            boolean_ = Color(0xFFFFCC80),
            null_ = Color(0xFFBDBDBD),
            brace = Color(0xFFE0E0E0),
        )
    }
}

internal fun flattenJson(
    node: JsonNode,
    collapsed: Set<String>,
    colors: SyntaxColors = SyntaxColors.Light,
): List<JsonLine> {
    val lines = mutableListOf<JsonLine>()
    flattenNode(node, 0, "$", "", collapsed, colors, lines)
    return lines
}

private fun flattenNode(
    node: JsonNode,
    depth: Int,
    path: String,
    nodeId: String,
    collapsed: Set<String>,
    c: SyntaxColors,
    lines: MutableList<JsonLine>,
) {
    when (node) {
        is JsonNode.ObjectNode -> {
            val id = nodeId.ifEmpty { "root" }
            val isCollapsed = id in collapsed
            if (isCollapsed) {
                lines.add(JsonLine(depth, buildAnnotatedString {
                    colored("{ ", c.brace); colored("${node.entries.size} items", c.null_); colored(" }", c.brace)
                }, path, id, isCollapsible = true, childCount = node.entries.size))
            } else {
                lines.add(JsonLine(depth, buildAnnotatedString { colored("{", c.brace) }, path, id, isCollapsible = true, childCount = node.entries.size))
                node.entries.forEachIndexed { i, (key, value) ->
                    val childPath = "$path.$key"
                    val childId = "$id.$key"
                    val comma = i < node.entries.size - 1
                    flattenEntry(key, value, depth + 1, childPath, childId, collapsed, c, lines, comma)
                }
                lines.add(JsonLine(depth, buildAnnotatedString { colored("}", c.brace) }, path, "$id.close", isCollapsible = false, childCount = null, isClosingBrace = true))
            }
        }
        is JsonNode.ArrayNode -> {
            val id = nodeId.ifEmpty { "root" }
            val isCollapsed = id in collapsed
            if (isCollapsed) {
                lines.add(JsonLine(depth, buildAnnotatedString {
                    colored("[ ", c.brace); colored("${node.elements.size} items", c.null_); colored(" ]", c.brace)
                }, path, id, isCollapsible = true, childCount = node.elements.size))
            } else {
                lines.add(JsonLine(depth, buildAnnotatedString { colored("[", c.brace) }, path, id, isCollapsible = true, childCount = node.elements.size))
                node.elements.forEachIndexed { i, element ->
                    val childPath = "$path[$i]"
                    val childId = "$id[$i]"
                    val comma = i < node.elements.size - 1
                    when (element) {
                        is JsonNode.ObjectNode, is JsonNode.ArrayNode -> {
                            flattenNode(element, depth + 1, childPath, childId, collapsed, c, lines)
                            if (comma && lines.isNotEmpty()) appendComma(lines, c)
                        }
                        else -> {
                            lines.add(JsonLine(depth + 1, buildAnnotatedString {
                                appendValue(element, c)
                                if (comma) colored(",", c.brace)
                            }, childPath, childId, isCollapsible = false, childCount = null))
                        }
                    }
                }
                lines.add(JsonLine(depth, buildAnnotatedString { colored("]", c.brace) }, path, "$id.close", isCollapsible = false, childCount = null, isClosingBrace = true))
            }
        }
        else -> {
            lines.add(JsonLine(depth, buildAnnotatedString { appendValue(node, c) }, path, nodeId, isCollapsible = false, childCount = null))
        }
    }
}

private fun flattenEntry(
    key: String, value: JsonNode, depth: Int, path: String, id: String,
    collapsed: Set<String>, c: SyntaxColors, lines: MutableList<JsonLine>, comma: Boolean,
) {
    when (value) {
        is JsonNode.ObjectNode, is JsonNode.ArrayNode -> {
            lines.add(JsonLine(depth, buildAnnotatedString {
                colored("\"$key\"", c.key); colored(": ", c.brace)
            }, path, "$id.label", isCollapsible = false, childCount = null))
            flattenNode(value, depth, path, id, collapsed, c, lines)
            if (comma && lines.isNotEmpty()) appendComma(lines, c)
        }
        else -> {
            lines.add(JsonLine(depth, buildAnnotatedString {
                colored("\"$key\"", c.key); colored(": ", c.brace)
                appendValue(value, c)
                if (comma) colored(",", c.brace)
            }, path, id, isCollapsible = false, childCount = null))
        }
    }
}

private fun appendComma(lines: MutableList<JsonLine>, c: SyntaxColors) {
    val last = lines.last()
    lines[lines.size - 1] = last.copy(text = buildAnnotatedString {
        append(last.text); colored(",", c.brace)
    })
}

private fun AnnotatedString.Builder.colored(text: String, color: Color) {
    pushStyle(SpanStyle(color = color))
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
