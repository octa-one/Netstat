package aam.netstat.internal.ui.common

/** How much of a preview is judged: about what one line on a card can show of it. */
private const val JUDGED_CHARS = 256

/** Said in the app's own voice, so a card sets it in Roboto: in mono it would pass for the body's text. */
internal const val BINARY_PREVIEW = "Binary data"

/**
 * A stored body preview as a card's one line, or null when there is no body. A preview is always
 * decoded as text, so an image's is "?PNG" and noise: such a body is only said to be binary.
 */
internal fun bodyPreviewLine(preview: String?): String? = when {
    preview.isNullOrBlank() -> null
    preview.take(JUDGED_CHARS).any(::isNotText) -> BINARY_PREVIEW
    else -> preview
}

/** A character no text has: a control code, or what stands in for bytes that did not decode. */
internal fun isNotText(char: Char): Boolean = char.code == 0xFFFD || (char.isISOControl() && !char.isWhitespace())
