package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.Netstat

/**
 * One entry of the body card's view toggle: the pill [label] and the [renderer] behind it.
 * A null [renderer] means a built-in view the screen draws itself — [RAW_LABEL] (plain text,
 * file-backed and searchable) and [HEX_LABEL] (the hex dump).
 */
internal class BodyView(val label: String, val renderer: BodyRenderer?)

internal const val RAW_LABEL = "Raw"
internal const val HEX_LABEL = "Hex"

/**
 * Label the design gives each built-in decoded view (1e "JSON", 2c "Image", 2d "Form", 2e "XML",
 * 3g "GraphQL"), in the order they are offered.
 *
 * GraphQL comes before JSON deliberately: its body *is* JSON on the wire, and unreadable that way,
 * the operation buried in a `"query"` string. The first entry that claims the body wins, so the more
 * specific reading is the one the screen opens on, with Raw always a tap away.
 */
private val builtInViews: List<Pair<String, BodyRenderer>> = listOf(
    GRAPHQL_LABEL to GraphQlRenderer(),
    JSON_LABEL to JsonRenderer(),
    IMAGE_LABEL to ImageRenderer(),
    "Form" to FormDataRenderer(),
    "XML" to XmlRenderer(),
)

private val hexRenderer = HexRenderer()

/**
 * The single dispatch point for "what can this body be shown as": the ordered view list the
 * body card's pill row renders, and whose selected entry supplies the content area.
 *
 * Order follows the design: the most decoded view first (custom renderers before the built-ins),
 * then [RAW_LABEL], then [HEX_LABEL] — except for binary payloads (2g), where Hex leads and no
 * text view is offered as the primary. A body is never left without a view: Raw and Hex always
 * appear, so an unknown content type still renders.
 *
 * [customRenderers] defaults to whatever the host app registered via `Netstat.addBodyRenderer`.
 */
internal fun resolveBodyViews(
    contentType: String?,
    body: ByteArray?,
    customRenderers: List<BodyRenderer> = Netstat.getCustomRenderers(),
): List<BodyView> {
    val type = contentType.orEmpty()
    val bytes = body ?: ByteArray(0)
    fun BodyRenderer.handles(): Boolean = runCatching { canRender(type, bytes) }.getOrDefault(false)

    val views = mutableListOf<BodyView>()
    // Host renderers win over the built-ins — that is the point of registering one.
    customRenderers.filter { it.handles() }.forEach { views += BodyView("Decoded", it) }
    builtInViews.firstOrNull { (_, renderer) -> renderer.handles() }
        ?.let { (label, renderer) -> views += BodyView(label, renderer) }

    val binary = views.isEmpty() && hexRenderer.handles()
    if (binary) views += BodyView(HEX_LABEL, null)
    views += BodyView(RAW_LABEL, null)
    if (!binary) views += BodyView(HEX_LABEL, null)
    return views
}

/**
 * The built-in views [resolveBodyViews] did not offer, for the reader to force: a content type can
 * be wrong (XML sent as `text/plain`), and nothing else says what the body is. Each of them says so
 * itself when the body turns out not to be that. Not `inMemory` leaves only what reads the file.
 *
 * A host's renderer that refused the body is left out: `Render` is promised a body `canRender`
 * accepted, and one that throws while composing takes the app down.
 */
internal fun otherBodyViews(offered: List<BodyView>, inMemory: Boolean): List<BodyView> =
    builtInViews
        .filter { (label, renderer) -> offered.none { it.label == label } && (inMemory || renderer is ImageRenderer) }
        .map { (label, renderer) -> BodyView(label, renderer) }
