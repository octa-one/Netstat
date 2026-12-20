package aam.netstat.internal.export

import aam.netstat.internal.data.db.EntryEntity
import java.util.Base64

/**
 * What an export can say about one message's payload. Every format reads it through here, so they
 * agree on which bytes a message still has.
 *
 * A text message is whole when its preview is ([EntryEntity.previewComplete]) or when it outgrew
 * the preview and its file holds every byte — a file can be shorter than the message, cut at
 * `maxBodySize`. [truncated] then says so rather than passing the start off as the message. A binary message keeps its bytes in a file, or,
 * when small, in [EntryEntity.payload]; its preview is a `[binary, 12 B]` placeholder, which an
 * export must not present as the payload. Rows captured before that column existed have neither.
 */
internal class MessagePayload(
    /** The whole text, or as much of it as was kept. Null for a binary message. */
    val text: String?,
    /** A binary message's bytes, base64. Null when they were not kept, or the message is text. */
    val base64: String?,
    /** [text] is only the start of the payload. */
    val truncated: Boolean,
)

internal fun EntryEntity.payload(bodyResolver: (String) -> ByteArray?): MessagePayload {
    val file = bodyRef?.let(bodyResolver)
    val cut = { kept: ByteArray -> size != null && kept.size < size }
    if (!isText) {
        val bytes = file ?: payload
        return MessagePayload(
            text = null,
            base64 = bytes?.let { Base64.getEncoder().encodeToString(it) },
            truncated = bytes != null && cut(bytes),
        )
    }
    if (file != null) return MessagePayload(file.toString(Charsets.UTF_8), base64 = null, truncated = cut(file))
    // Without its file (deleted, or a failed write) a longer message is only its preview.
    return MessagePayload(text = preview, base64 = null, truncated = bodyRef != null || !previewComplete)
}
