package aam.netstat.internal.export

import aam.netstat.internal.data.db.BodyOmitted
import aam.netstat.internal.data.db.HttpRequestEntity
import aam.netstat.internal.ui.common.formatSize
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Base64

/** A stored body as an export can carry it: [text] when it is text, else its bytes as [base64]. */
internal class ExportBody(val text: String?, val base64: String?, val byteCount: Int)

/**
 * Judged by the bytes, not by the content type: `application/graphql` and a missing type are text,
 * and a zipped body called `text/plain` is not. [truncated] allows the last character to be cut.
 */
internal fun exportBody(bytes: ByteArray, contentType: String?, truncated: Boolean): ExportBody {
    val text = decodeText(bytes, contentType, truncated)
    return ExportBody(
        text = text,
        base64 = if (text == null) Base64.getEncoder().encodeToString(bytes) else null,
        byteCount = bytes.size,
    )
}

internal fun decodeText(bytes: ByteArray, contentType: String?, truncated: Boolean): String? {
    val charset = charsetOf(contentType)
    // Valid UTF-8 all the same, but nothing calls a text with NULs in it text.
    if (charset == Charsets.UTF_8 && bytes.any { it == 0.toByte() }) return null
    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val input = ByteBuffer.wrap(bytes)
    val output = CharBuffer.allocate((bytes.size * decoder.maxCharsPerByte().toDouble()).toInt() + 1)
    // endOfInput = false leaves an unfinished last character unread instead of failing on it.
    if (decoder.decode(input, output, false).isError) return null
    if (input.hasRemaining() && !truncated) return null
    output.flip()
    return output.toString()
}

private fun charsetOf(contentType: String?): Charset {
    val name = contentType?.substringAfter("charset=", "")?.substringBefore(';')?.trim(' ', '"', '\'')
    if (name.isNullOrEmpty()) return Charsets.UTF_8
    return runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
}

/** Why the request's body is not in the export, in words, or null when nothing is missing. */
internal fun HttpRequestEntity.missingBodyNote(): String? = when (bodyOmitted) {
    null -> null
    BodyOmitted.STREAMING -> "The body was a stream and was not captured."
    BodyOmitted.TOO_LARGE -> "The body${fullSize?.let { " (${formatSize(it)})" }.orEmpty()} was too large to capture."
    else -> "The body could not be captured."
}

internal fun cutBodyNote(kept: Long, fullSize: Long?): String =
    if (fullSize != null) "Only the first ${formatSize(kept)} of ${formatSize(fullSize)} were captured."
    else "Only the first ${formatSize(kept)} were captured."

/** What the formats without a field for it say of a call a mock rule had a hand in. */
internal const val MOCKED_NOTE = "Mocked: a rule on the device answered, failed or delayed this call"
