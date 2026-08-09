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
 * 3g "GraphQL", 3m "Stream"), in the order they are offered.
 *
 * GraphQL and Stream come before JSON deliberately: both bodies *are* JSON on the wire, and both
 * are unreadable that way — an operation buried in a `"query"` string, an answer split one token
 * per `data:` line. The first entry that claims the body wins, so the more specific reading is the
 * one the screen opens on, with Raw always a tap away.
 */
private val builtInViews: List<Pair<String, BodyRenderer>> = listOf(
    GRAPHQL_LABEL to GraphQlRenderer(),
    STREAM_LABEL to StreamRenderer(),
    "JSON" to JsonRenderer(),
    "Image" to ImageRenderer(),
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
