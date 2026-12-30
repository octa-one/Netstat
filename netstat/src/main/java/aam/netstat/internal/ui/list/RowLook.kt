package aam.netstat.internal.ui.list

import aam.netstat.internal.data.db.FeedRow
import aam.netstat.internal.data.db.TransactionKind
import aam.netstat.internal.protocol.GraphQlParser
import aam.netstat.internal.ui.common.ConnectionWords
import aam.netstat.internal.ui.common.bodySizeLabel
import aam.netstat.internal.ui.common.formatDuration
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.common.isNotText
import aam.netstat.internal.ui.common.isSentFrame
import aam.netstat.internal.ui.detail.HttpCodeExplanations
import aam.netstat.internal.ui.detail.WsConnState
import aam.netstat.internal.ui.detail.wsCloseIsAbnormal
import aam.netstat.internal.ui.detail.wsCloseMeaning
import aam.netstat.internal.ui.detail.wsConnState

/** The colour a slot of a row takes, by name: resolved in the composition, which knows the theme. */
internal enum class RowTone { Method, Teal, Purple, Warn, Error, Neutral }

/**
 * What fills the slots of a list row. Every kind of entry has the same ones, so a row differs from its
 * neighbour in words, never in layout. First what the entry is: its type with one or two facts, and
 * its title. Under the title what happened, when there is something: an error, a payload. Last, quiet,
 * where it belongs: its place, its tags.
 * It is a line to scan, not a summary: the rest is a tap away.
 * Pure, so `RowLookTest` pins which words go where.
 */
internal class RowLook(
    /** What kind of entry it is, in [typeTone]. Within one connection, what kind of message. */
    val type: String,
    val typeTone: RowTone,
    /**
     * What the entry is called. Null only within one connection, for a message without a name: the
     * type says its kind, and the connection's name would repeat on every row.
     */
    val title: String?,
    val titleMuted: Boolean = false,
    /** False for a title a search never looked in: the connection's name, or a word of ours. */
    val titleIsSearched: Boolean = true,
    /** Where the entry belongs: a host, or a connection's address. Empty when the title says it. */
    val place: String = "",
    /** After the type: how long a call took, how much a socket said, what kind of message it is. */
    val facts: String = "",
    /** What went wrong, in [alertTone]: ahead of [payload] when there are both. */
    val alert: String? = null,
    val alertTone: RowTone = RowTone.Error,
    val payload: RowPayload? = null,
    /** A message has none: its tags are its connection's, whose row has them. */
    val tags: List<String> = emptyList(),
)

/**
 * [scoped]: the list is narrowed to this row's connection, so the type says what kind of message
 * it is rather than repeating the protocol, and the place is left out.
 */
internal fun rowLook(summary: FeedRow, scoped: Boolean): RowLook = when {
    summary.isFrame -> messageLook(summary, scoped)

    // Shaped like its messages, not like the GET that opened it: the two have to look related.
    summary.isConnection -> {
        val words = ConnectionWords.of(summary.protocol)
        // Many sockets live at the root, and "/" names none of them: the host moves up instead.
        val path = summary.path?.takeIf { it.isNotEmpty() && it != "/" }
        val host = summary.host.orEmpty()
        RowLook(
            type = words.badge,
            typeTone = RowTone.Teal,
            title = path ?: host.ifEmpty { summary.url.orEmpty() },
            titleMuted = !summary.socketState.isLive,
            alert = summary.failure(),
            place = if (path == null) "" else host,
            tags = summary.tagWords(),
            facts = words.count(summary.connectionFrames ?: 0),
        )
    }

    // The title is the operation. The method and path are left to the detail screen: nearly every
    // operation of an app shares them.
    summary.kind == TransactionKind.GRAPHQL -> {
        val errors = summary.gqlErrorCount ?: 0
        val failure = summary.failure()
        val gqlErrors = if (errors > 0) {
            joined(if (errors == 1) "1 error" else "$errors errors", summary.gqlErrorCode)
        } else {
            null
        }
        RowLook(
            type = "GQL",
            typeTone = RowTone.Purple,
            title = summary.opName ?: summary.path.orEmpty(),
            // A 200 whose body carried errors is not a success, and nothing but this says so.
            alert = when {
                failure != null -> failure
                summary.isHttpError -> summary.httpError(because = gqlErrors)
                else -> gqlErrors
            },
            alertTone = if (failure != null || summary.isHttpError) RowTone.Error else RowTone.Warn,
            // Only the query's hash was sent, so there is no document to open (3c).
            place = joined(summary.host, "persisted".takeIf { summary.gqlPersisted }),
            tags = summary.tagWords(),
            facts = joined(
                summary.opType.takeIf { summary.opName != null },
                summary.duration(),
                // With "MOCKED" ahead of them all three do not fit a narrow phone. The size gives way,
                // whoever answered: the details still say it.
                summary.responseSizeLabel().takeUnless { summary.mocked },
            ),
        )
    }

    else -> RowLook(
        type = summary.method.orEmpty(),
        typeTone = RowTone.Method,
        title = summary.path ?: summary.url.orEmpty(),
        alert = summary.failure() ?: if (summary.isHttpError) summary.httpError() else null,
        // Without a message of its own, the body still says more than the code.
        payload = if (summary.isHttpError && summary.errorMessage() == null) summary.errorText() else null,
        place = summary.host.orEmpty(),
        tags = summary.tagWords(),
        facts = joined(summary.duration(), summary.responseSizeLabel()),
    )
}

private fun messageLook(summary: FeedRow, scoped: Boolean): RowLook {
    val words = ConnectionWords.of(summary.protocol)
    if (summary.isCloseFrame) {
        val code = summary.closeCode
        val reason = code?.let { joined(it.toString(), wsCloseMeaning(it, summary.closeReason)) }
        val abnormal = wsCloseIsAbnormal(code)
        return RowLook(
            type = words.badge,
            typeTone = RowTone.Teal,
            // A closing handshake is two frames, one each way; titled alike they read as a duplicate.
            title = if (isSentFrame(summary.status)) "Close sent" else "Close received",
            titleMuted = true,
            titleIsSearched = false,
            alert = reason?.takeIf { abnormal },
            place = if (scoped) "" else summary.connectionLabel(),
            facts = reason?.takeIf { !abnormal }.orEmpty(),
        )
    }

    val label = summary.label
    val graphQlWs = summary.kind == TransactionKind.GRAPHQL_WS
    // A graphql-ws envelope is unwrapped here rather than at capture, so the frame screen still
    // shows what was on the wire. One without a payload (a ping) has nothing more to say.
    val envelope = if (graphQlWs) GraphQlParser.parseWsMessage(summary.preview) else null
    val payload = when {
        // Its preview is a "[binary, 12 B]" placeholder, and the size has its own place.
        summary.subtype == "binary" -> null
        envelope != null -> envelope.preview.said()
        else -> summary.preview.said()
    }
    // Scoped, the type says the kind.
    val ownTitle = summary.name?.takeIf { it.isNotBlank() } ?: label?.takeIf { !scoped || payload == null }
    val byConnection = !scoped && ownTitle == null && payload != null
    val title = when {
        ownTitle != null -> ownTitle
        byConnection -> summary.connectionTitle()
        payload != null -> null
        else -> "${summary.subtype ?: words.message} ${words.message}".replaceFirstChar { it.uppercase() }
    }
    val isError = graphQlWs && label in GRAPHQL_WS_ERRORS
    val kind = label?.takeIf { !scoped && it != title }
    // Not when the kind is already the title: "PINGREQ" under "PINGREQ" says it twice.
    val kindInType = scoped && label != null && label != title
    return RowLook(
        type = if (kindInType) label.orEmpty() else words.badge,
        typeTone = when {
            !kindInType -> RowTone.Teal
            isError -> RowTone.Warn
            graphQlWs && label in GRAPHQL_WS_DATA -> RowTone.Purple
            else -> RowTone.Neutral
        },
        title = title,
        titleMuted = summary.isHeartbeat,
        titleIsSearched = ownTitle != null,
        payload = payload,
        alert = label?.takeIf { isError && !kindInType },
        alertTone = RowTone.Warn,
        // A heartbeat only says that its connection is alive: it gets the shortest card there is.
        place = if (scoped || (summary.isHeartbeat && payload == null)) "" else summary.connectionPlace(titled = byConnection),
        facts = joined(kind?.takeIf { !isError }, summary.size.asSize()),
    )
}

private val GRAPHQL_WS_ERRORS = setOf("error", "connection_error")
private val GRAPHQL_WS_DATA = setOf("next", "data", "subscribe", "start", "complete", "stop")

/** What protocols call the messages that only keep a connection open. */
private val HEARTBEATS = setOf("ping", "pong", "pingreq", "pingresp", "ka", "heartbeat")

private val FeedRow.isHeartbeat: Boolean
    get() = name.isNullOrBlank() && label?.lowercase() in HEARTBEATS

private fun FeedRow.failure(): String? =
    if (status == "failed") errorType ?: errorMessage ?: "Request failed" else null

private val FeedRow.isHttpError: Boolean
    get() = status != "failed" && (statusCode ?: 0) >= 400

/** `Not Found · No address for this user`: what the code means, then why, in the server's words. */
private fun FeedRow.httpError(because: String? = null): String {
    val meaning = HttpCodeExplanations.reasonPhrase(statusCode ?: 0).ifEmpty { "HTTP error" }
    // Many servers answer a 404 with "Not Found", or "not_found".
    val why = (because ?: errorMessage())?.takeIf { it.letters() != meaning.letters() }
    return joined(meaning, why)
}

private fun FeedRow.errorMessage(): String? = jsonErrorMessage(errorBody)?.take(MAX_ROW_PAYLOAD)

/** The body as a row can say it. An error page is markup, and bytes that are not text say nothing. */
private fun FeedRow.errorText(): RowPayload? {
    val body = errorBody?.takeUnless { it.trimStart().startsWith("<") || it.any(::isNotText) }
    return body.said()?.takeIf { it.text != "{}" && it.text != "[]" }
}

private fun String.letters(): String = filter { it.isLetter() }.lowercase()

private fun FeedRow.duration(): String? = durationMs?.takeIf { it > 0 }?.let { formatDuration(it) }

private fun FeedRow.tagWords(): List<String> = tagList().map { it.trim() }

/** Host and path, not the short name: it is what a mute names, and two sockets on one host differ. */
private fun FeedRow.connectionLabel(): String = connectionDisplay(connectionKey(host, path))

/** The part of [connectionLabel] that names the connection: its last segment. */
private fun FeedRow.connectionEnd(): String {
    val label = connectionLabel()
    val slash = label.lastIndexOf('/')
    return if (slash > 0 && slash < label.lastIndex) label.substring(slash) else ""
}

/** What a message without a name is titled by: the part that names its connection, else the host. */
private fun FeedRow.connectionTitle(): String = connectionEnd().removePrefix("/").ifEmpty { connectionLabel() }

/** The address, less what the title already says when the message is [titled] by its connection. */
private fun FeedRow.connectionPlace(titled: Boolean): String = when {
    !titled -> connectionLabel()
    connectionEnd().isEmpty() -> ""
    else -> connectionLabel().removeSuffix(connectionEnd())
}

/** Of the response: what a call was slow or fast to bring. Never the kept part of a cut body as all of it. */
private fun FeedRow.responseSizeLabel(): String? =
    responseSize?.let { bodySizeLabel(it, responseTruncated, responseFullSize) }

private fun Long?.asSize(): String? = this?.takeIf { it > 0 }?.let { formatSize(it) }

private fun joined(vararg parts: String?): String =
    parts.filter { !it.isNullOrBlank() }.joinToString(" · ")

/** A payload as a row says it: JSON by its values ([jsonDigest]), anything else as it is. */
private fun String?.said(): RowPayload? = jsonDigest(this, MAX_ROW_PAYLOAD) ?: oneLine()?.let { RowPayload(it) }

/**
 * A payload as one line of text. Cut well past what two lines show, since a preview can be kilobytes
 * and the row lays out all of it.
 */
private fun String?.oneLine(): String? =
    this?.take(MAX_ROW_PAYLOAD)?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }
        ?.joinToString(" ")?.takeIf { it.isNotEmpty() }

private const val MAX_ROW_PAYLOAD = 400

/**
 * A socket's state, from the same status mapping its screen uses, so the row and the screen agree.
 * The row has no close frame to hand, which only matters for a status the capture never writes.
 */
internal val FeedRow.socketState: WsConnState
    get() = wsConnState(status, hasCloseFrame = false)

/** A connection still open: its age keeps ticking. */
internal val FeedRow.isLiveConnection: Boolean
    get() = isConnection && socketState.isLive

/** A call that has no answer yet. A connection says more than that ([isLiveConnection]). */
internal val FeedRow.isPending: Boolean
    get() = !isFrame && !isConnection && status == "in_progress"
