package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.SectionLabel
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Shared building blocks for the Netstat inspector, transcribed from the
 * `Netstat.dc.html` design doc. Used by the transaction list and detail screens.
 */

/** Redacted header/field values are stored as this sentinel by the capture pipeline. */
internal const val REDACTION_SENTINEL = "**"

private const val MASKED_DOTS = "•••••••••••"

/**
 * How far in from a card's edge its content starts.
 *
 * One number, because three things have to agree on it or the card visibly comes apart: the header,
 * the rows, and the rule between two rows ([NetstatDivider], which is inset to line up with the
 * text it separates rather than cutting the card in half).
 */
internal val CardInset = 14.dp

/**
 * What a row inside a card is padded by.
 *
 * The rows of the app used to sit on 10, 11, 12 and 13dp depending on which screen wrote them, with
 * no rule behind the difference — a header row and a fingerprint row are the same kind of thing and
 * now measure the same. Rows that are *tap targets* (`NetstatDrillRow`, the list item) are not this
 * and keep their own taller padding, since there the height is the target.
 */
internal val CardRowPadding = PaddingValues(horizontal = CardInset, vertical = 11.dp)

/** What a card or a row that is itself a tap target is padded by: taller, since its height is the target. */
internal val CardActionPadding = PaddingValues(horizontal = CardInset, vertical = 13.dp)

/**
 * The card *surface* — the 16dp rounding and the fill — with no opinion about what lays out on it.
 *
 * [NetstatCard] is the common case and stacks a column on it, but plenty of card-shaped things in
 * the design are a `Row` (a drill row, a banner) or a `Box` (the import sheet's drop target), and
 * before this they each re-spelled `clip(NetstatShapes.Card).background(NetstatColors.Card)` — which
 * is how one of them ends up on a different radius from the card beside it.
 */
@Composable
@ReadOnlyComposable
internal fun Modifier.netstatCardSurface(
    color: Color = NetstatColors.Card,
    shape: Shape = NetstatShapes.Card,
): Modifier = clip(shape).background(color)

/** [netstatCardSurface] for the two gradient cards — the secure hero of 1j and the error banner. */
internal fun Modifier.netstatCardSurface(
    brush: Brush,
    shape: Shape = NetstatShapes.Card,
): Modifier = clip(shape).background(brush)

/** The design's universal container: flat card surface, rounded 16dp, content stacked in a column. */
@Composable
internal fun NetstatCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** A secondary menu of actions on the card; only used alongside [onClick]. */
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    color: Color = NetstatColors.Card,
    shape: Shape = NetstatShapes.Card,
    contentPadding: PaddingValues = PaddingValues(CardInset),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.netstatCardSurface(color, shape)
    val interactive = when {
        onClick != null && onLongClick != null -> base.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = onLongClickLabel,
        )
        onClick != null -> base.clickable(onClick = onClick)
        else -> base
    }
    Column(
        modifier = interactive.padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * Declares the rows of a [NetstatSectionCard] / [NetstatRowsCard], the way `LazyListScope` declares
 * items: the card collects them first and then draws them, which is what lets it own every rule and
 * the air at the bottom instead of asking each screen to remember them.
 */
internal class NetstatCardScope internal constructor() {

    internal val rows = mutableListOf<@Composable () -> Unit>()

    /**
     * One row of the card. The card puts the rule above it — full-bleed under a header, inset
     * between two rows — and the last row gets the bottom air. Emit as many as the data has; a
     * card declaring none is its header alone.
     */
    fun row(content: @Composable () -> Unit) {
        rows += content
    }
}

/**
 * A card that is a header over rows — headers, cookies, query parameters, fingerprints (1e/1m/1t).
 *
 * The caller declares rows and nothing else. Which rule goes where and how much air the bottom edge
 * needs are properties of the card, not of the screen using it, so they live here once: see
 * [CardHeaderDivider] for why the first rule is full-bleed and [CardBottomSpacer] for the air.
 *
 * [revealed] is for the collapsible form: it animates the rows *and* their chrome, so a closed card
 * is exactly its header with no rule dangling under it. Left at its default the card composes
 * open and never animates — including when rows arrive late, which must not look like a tap
 * nobody made.
 */
@Composable
internal fun NetstatSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    revealed: Boolean = true,
    content: NetstatCardScope.() -> Unit,
) {
    val rows = NetstatCardScope().apply(content).rows
    NetstatCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        CardSectionHeader(
            title = title,
            count = count,
            leadingIcon = leadingIcon,
            badge = badge,
            onClick = onClick,
            trailing = trailing,
            action = action,
        )
        // The rows are revealed from the top down, clipped to the growing card rather than sliding
        // in from somewhere: the card is the surface being opened, so nothing may be drawn outside
        // it, and the fade keeps the first row from appearing to slam into the header.
        AnimatedVisibility(
            visible = revealed,
            enter = expandVertically(
                animationSpec = tween(CardRevealMillis, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(CardRevealMillis)),
            exit = shrinkVertically(
                animationSpec = tween(CardRevealMillis, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(tween(CardRevealMillis)),
        ) {
            Column(Modifier.fillMaxWidth().background(NetstatColors.Card)) {
                rows.forEachIndexed { index, row ->
                    if (index == 0) CardHeaderDivider() else NetstatDivider()
                    row()
                }
                if (rows.isNotEmpty()) CardBottomSpacer()
            }
        }
    }
}

/**
 * The scrolling body of a detail screen: a column of cards down the screen's gutters.
 *
 * Every detail screen is this, and each of them used to spell it out — the same four paddings, the
 * same gap, the same trailing spacer. It is worth owning centrally for one of those in particular:
 * `bottom` has to be the screen's own padding *plus* [systemBottomInset], because the window draws
 * under the navigation bar and the last card would otherwise end beneath it. That is the rule this
 * function exists to make unforgettable.
 *
 * [innerPadding] is what the scaffold hands the content lambda; it is applied outside the scroll,
 * so the app bar insets the viewport rather than scrolling with it. Screens whose content is a
 * separate composable are handed it through [modifier] instead and leave this alone.
 */
@Composable
internal fun NetstatCardColumn(
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(innerPadding)
            .scrollEdge(scrollState)
            .verticalScroll(scrollState)
            .padding(
                start = CardInset,
                end = CardInset,
                top = CardInset,
                bottom = CardInset + systemBottomInset(),
            ),
        verticalArrangement = Arrangement.spacedBy(CardColumnGap),
    ) {
        content()
        // The design ends a screen a little short of its own bottom padding; every screen used to
        // add this by hand and one of them always forgot.
        Spacer(Modifier.height(4.dp))
    }
}

/** What separates two cards of a [NetstatCardColumn]. */
private val CardColumnGap = 12.dp

/**
 * Design 4b — a field group: a caps strip and its rule over a set of fields fixed at design time.
 *
 * The same construction as [NetstatSectionCard] and deliberately so; what differs is that there is
 * nothing here to count and nothing to collapse, so the header carries no chrome, and the body is
 * a block of values rather than a list of rows, so nothing is ruled off inside it. Reach for this
 * when the fields were chosen when the screen was written — "Subject", "Certificate", "Key &
 * signature". If the number of rows is a runtime fact, it is a [NetstatSectionCard] instead.
 *
 * [trailing] is the right-hand end of the strip — "12 days left".
 */
@Composable
internal fun NetstatFieldGroupCard(
    label: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    NetstatCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        CardSectionHeader(title = label, style = CardHeaderStyle.FieldGroup, trailing = trailing)
        CardHeaderDivider()
        Column(
            modifier = Modifier.padding(CardInset),
            verticalArrangement = Arrangement.spacedBy(FieldGroupGap),
            content = content,
        )
    }
}

/** What separates two fields of a [NetstatFieldGroupCard]. */
private val FieldGroupGap = 11.dp

/**
 * Design 4d — a tile: a caps caption inline above one block, with no strip and no rule.
 *
 * The exception to the strip-and-rule construction, and the reason that rule is about *bodies*
 * rather than labels: a strip only makes sense over a list. One number, one chart, one cloud of
 * chips, one code string — the caption belongs to the block and stays inside it. "Status", "Frame
 * rate", "Subject alternative names".
 *
 * [trailing] is the right-hand end of the caption line — "peak 8/s".
 */
@Composable
internal fun NetstatTileCard(
    label: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    NetstatCard(modifier.fillMaxWidth()) {
        if (trailing == null) {
            SectionLabel(label)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(label)
                Spacer(Modifier.weight(1f))
                trailing()
            }
        }
        Spacer(Modifier.height(TileCaptionGap))
        Column(verticalArrangement = Arrangement.spacedBy(TileCaptionGap), content = content)
    }
}

/** Caption to block, and block to block, inside a [NetstatTileCard]. */
private val TileCaptionGap = 11.dp

/**
 * Design 4c — a screen section: the same caps label on the screen background, captioning a stack
 * of cards rather than sitting inside one.
 *
 * The only header that lives outside a card, because it belongs to none of them — "Saved presets",
 * "In this response". Bold 14 here would out-rank the card titles underneath it. It takes no rule
 * for the same reason it takes no card: the gap to the stack is the boundary.
 */
@Composable
internal fun NetstatScreenSection(
    label: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(label)
            if (count != null) Pill(count.toString())
        }
        content()
    }
}

/**
 * A card that is rows and nothing else — the TLS values of 1x, the related headers of the status
 * sheet.
 *
 * Its two ends are the same thing, so unlike [NetstatSectionCard] it wants no bottom air: a row
 * pads itself equally top and bottom already.
 */
@Composable
internal fun NetstatRowsCard(
    modifier: Modifier = Modifier,
    content: NetstatCardScope.() -> Unit,
) {
    val rows = NetstatCardScope().apply(content).rows
    NetstatCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        rows.forEachIndexed { index, row ->
            if (index > 0) NetstatDivider()
            row()
        }
    }
}

/** How long a [NetstatSectionCard] takes to open; the chevron that turns with it shares it. */
internal const val CardRevealMillis = 200

/** Masked dots + amber "redacted" chip — how every redacted value renders (headers, fields). */
@Composable
internal fun RedactedValue(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MaskedDots()
        Pill("redacted", RolePalette.Warn)
    }
}

/** The dotted mask standing in for a redacted value. */
@Composable
internal fun MaskedDots(modifier: Modifier = Modifier) {
    Text(
        MASKED_DOTS,
        style = NetstatType.Meta.copy(color = NetstatColors.TextFaint, letterSpacing = 0.12.em),
        modifier = modifier,
    )
}


/** The empty edge around [CopyIconButton]'s glyph: an offset by it ends the glyph, not its touch target, at the card's text edge. */
internal val CopyIconInset = 11.dp

/**
 * The shared copy affordance (2k). The design draws an 18dp glyph, which on its own is far under
 * the 44dp minimum touch target — copy is the most-used gesture in the inspector, so the glyph is
 * kept at its design size and centered inside a 40dp circular hit area. Also used for the
 * destructive preset delete (pass [icon] / [tint]).
 */
@Composable
internal fun CopyIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.ContentCopy,
    tint: Color = NetstatColors.TextMuted,
    iconSize: Dp = 18.dp,
    targetSize: Dp = 40.dp,
) {
    Box(
        modifier = modifier.size(targetSize).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * The one hairline in the app: between the rows of a card, between the sections of a sheet.
 *
 * Inset by default, because the common case is separating two rows of one card — a rule that ran
 * edge to edge would read as the card ending there, and it would meet the 16dp corner rounding at
 * the first and last row, which visibly shortens it. The inset is only legible if it lines up with
 * something, so it is exactly the horizontal padding of [KeyValueRow] and [CardSectionHeader]: the
 * rule starts where the text above it starts.
 *
 * Pass `inset = 0.dp` for the other job — a boundary *between* sections rather than between rows
 * (a sheet's pinned footer, a card's last row before a group of a different kind). Those want the
 * full bleed; an inset line there floats and reads as detached.
 *
 * The margins are transparent, so whatever the divider sits on shows through them — that is why a
 * sheet only has to override the [color].
 */
@Composable
internal fun NetstatDivider(
    modifier: Modifier = Modifier,
    color: Color = NetstatColors.Divider,
    inset: Dp = DividerInset,
) {
    Spacer(
        modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .height(1.dp)
            .background(color),
    )
}

/** Matches [KeyValueRow] / [CardSectionHeader] horizontal padding — keep the three in step. */
private val DividerInset = CardInset

/**
 * The rule directly under a card's header row — full-bleed, unlike [NetstatDivider].
 *
 * The header is not one of the rows: it names the card and the rule is where it ends, so it runs
 * edge to edge and closes the header off. An inset one would read as though the header were the
 * first row of the list under it.
 */
@Composable
internal fun CardHeaderDivider(modifier: Modifier = Modifier, color: Color = NetstatColors.Divider) {
    NetstatDivider(modifier, color = color, inset = 0.dp)
}

/**
 * The air a card owes its bottom edge when it ends on a row.
 *
 * A row pads itself equally at both ends, but what sits above the first one is a [CardSectionHeader]
 * — a [SectionHeaderHeight] target, which leaves more room over its title than a row leaves under
 * its value — and the 16dp corner rounding takes more off the bottom of a card than off the top.
 * Without this the last row reads as squeezed against the edge. Cards whose first and last child
 * are both rows are already even and do not want it.
 */
@Composable
internal fun CardBottomSpacer(space: Dp = CardBottomSpace) {
    Spacer(Modifier.height(space))
}

/** What a card's last row is short of the air its header leaves at the top. */
private val CardBottomSpace = 4.dp

/**
 * Which dressing a card header wears (design 4a–4d).
 *
 * Not a free choice: it follows from what is under the header, and the design's own test decides
 * it — *can the row count change at runtime?* If yes the header is a control (it counts, it
 * collapses) and is typeset as one; if no there is nothing to count or collapse and the header is
 * a caption. The construction is identical either way — strip, full-bleed rule, body — so the two
 * never fight, and the absence of chrome is the whole signal.
 */
internal enum class CardHeaderStyle(internal val height: Dp) {
    /** 4a — Roboto Medium 14 over a list whose length is only known at runtime. */
    Section(46.dp),

    /** 4b — Roboto Medium 11 caps over a set of fields fixed at design time. */
    FieldGroup(40.dp),
}

/**
 * A card's section header: title, optional [count] chip or [badge] slot, optional [leadingIcon]
 * and a trailing slot (copy / expand affordance) — "Headers 12", "Parameters 5",
 * "Body application/json 4.1 KB".
 *
 * Whichever [style] it wears, it is a strip with a full-bleed rule under it ([CardHeaderDivider]).
 * That pairing is the rule the design is built on, and its converse is banned outright: a caps
 * label sharing the body's padding column with no boundary under it reads as a field whose value
 * failed to load.
 */
@Composable
internal fun CardSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    style: CardHeaderStyle = CardHeaderStyle.Section,
    leadingIcon: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val base = modifier.fillMaxWidth()
    // [SectionHeaderHeight] *is* the height, whether the header holds a bare title, a chip or a
    // 40dp copy button. So the vertical padding is only the clearance that button needs inside it,
    // and everything shorter is centred by the constraint; real padding on top of the constraint
    // made a header as tall as its content plus 26dp, which a chip or a wrapped title overflowed.
    //
    // Horizontally the two trailing slots do differ: an [action] is a 40dp target carrying its own
    // optical inset, a [trailing] chip carries none and is inset like any other content.
    Row(
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base)
            .heightIn(min = style.height)
            .padding(
                start = CardInset,
                end = if (action != null) SectionHeaderClearance else CardInset,
                top = SectionHeaderClearance,
                bottom = SectionHeaderClearance,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leadingIcon?.invoke()
        when (style) {
            CardHeaderStyle.Section -> Text(title, style = NetstatType.CardTitle)
            CardHeaderStyle.FieldGroup -> SectionLabel(title)
        }
        if (count != null) Pill(count.toString())
        badge?.invoke()
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
        action?.invoke()
    }
}

/** The design's card-header height (1e/1m) — one number, whatever the header holds. */
private val SectionHeaderHeight = 46.dp

/** What the 40dp copy button needs to clear [SectionHeaderHeight]; everything shorter is centred. */
private val SectionHeaderClearance = 3.dp

/**
 * The single key/value row anatomy of the design: a fixed-width mono key beside a flexible value,
 * with optional qualifier [tags] ("decoded", "1 of 2") wrapping after it. Shared by the headers
 * cards (1o), the query parameters of 1t and the cookies of 1u, so the 138dp key column and the
 * row padding are defined once. A value equal to [REDACTION_SENTINEL] renders as [RedactedValue].
 *
 * Callers stack these inside a [NetstatCard] separated by [NetstatDivider] hairlines.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyValueRow(
    name: String,
    value: String,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 138.dp,
    tags: List<String> = emptyList(),
    tagTone: RoleColors = RolePalette.Neutral,
) {
    val redacted = value == REDACTION_SENTINEL
    Row(
        modifier = modifier.fillMaxWidth().padding(CardRowPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        // A row carrying chips centres them against the value; a plain one top-aligns so the key
        // stays on the first line of a value that wraps.
        verticalAlignment = if (redacted || tags.isNotEmpty()) Alignment.CenterVertically else Alignment.Top,
    ) {
        Text(name, style = NetstatType.Meta.copy(color = NetstatColors.TextTertiary), modifier = Modifier.width(keyWidth))
        when {
            redacted -> RedactedValue(modifier = Modifier.weight(1f))
            tags.isEmpty() -> Text(
                value,
                style = NetstatType.Meta.copy(color = NetstatColors.TextPrimary),
                modifier = Modifier.weight(1f),
            )
            else -> FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(value, style = NetstatType.Meta.copy(color = NetstatColors.TextPrimary))
                tags.forEach { Pill(it, tagTone) }
            }
        }
    }
}

/** A header row — [KeyValueRow] over the joined values, kept so header callers read as headers. */
@Composable
internal fun HeaderValueRow(
    name: String,
    values: List<String>,
    modifier: Modifier = Modifier,
    keyWidth: Dp = 138.dp,
) {
    KeyValueRow(name = name, value = values.joinToString(", "), modifier = modifier, keyWidth = keyWidth)
}
 
/**
 * Stat cells side by side, all as tall as the tallest: a value may be larger, or wrap, in one of them.
 * Each cell takes the modifier it is handed.
 */
@Composable
internal fun StatRow(modifier: Modifier = Modifier, content: @Composable RowScope.(cell: Modifier) -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content(Modifier.weight(1f).fillMaxHeight())
    }
}

/**
 * A label-over-value cell used by the detail 2x2 stat grid (1d/1L) and the WS frame grid (1n).
 * [valueFontSize] defaults to the 17sp primary size; pass 15sp for secondary cells (Protocol,
 * Duration) per the design. [valueFontFamily] can switch to Roboto (e.g. the WS "Received" cell),
 * and [leadingIcon] adds a small glyph before the value (the WS direction arrow).
 * [valueSuffix] renders a smaller de-emphasized trailing run (e.g. "200" + " OK");
 * [valueSuffixColor] overrides its color (e.g. muted "0x1" after an opcode).
 */
@Composable
internal fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = NetstatColors.TextPrimary,
    valueFontSize: TextUnit = 17.sp,
    valueFontFamily: FontFamily = MonoFamily,
    leadingIcon: ImageVector? = null,
    valueSuffix: String? = null,
    valueSuffixColor: Color? = null,
) {
    Column(
        modifier = modifier
            .clip(NetstatShapes.Card)
            .background(NetstatColors.Card)
            .padding(CardActionPadding),
    ) {
        Text(text = label.uppercase(), style = NetstatType.SectionLabel)
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = valueColor,
                    modifier = Modifier.height(16.dp).padding(end = 4.dp),
                )
            }
            Text(
                text = value,
                style = NetstatType.StatValue.copy(
                    fontSize = valueFontSize,
                    fontFamily = valueFontFamily,
                    color = valueColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (valueSuffix != null) {
                Text(
                    text = " $valueSuffix",
                    style = NetstatType.StatValue.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = valueFontFamily,
                        color = valueSuffixColor ?: valueColor,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatCardPreview() {
    NetstatTheme {
        NetstatCard(modifier = Modifier.padding(12.dp)) {
            Text("Card title", style = NetstatType.CardTitle)
            Spacer(Modifier.height(6.dp))
            Text("Card body content", style = NetstatType.Body)
        }
    }
}

/**
 * Every card shape of the design system down one screen — designs 4a–4d.
 *
 * The first four are [NetstatSectionCard] (4a) and show what its header has to absorb — a bare
 * title, a count, a chip, a 40dp copy button — while staying one height. Then [NetstatFieldGroupCard]
 * (4b), the same strip and rule in caps with no chrome, and [NetstatTileCard] (4d), the exception
 * that keeps its caption inline because its body is one block rather than a list.
 *
 * What decides which is the design's test, in order: does it caption more than one card
 * ([NetstatScreenSection]); is the body one block (4d); can the row count change at runtime (4a);
 * otherwise 4b.
 */
@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 720)
@Composable
private fun NetstatCardShapesPreview() {
    val values = listOf("application/json", "no-cache")
    NetstatTheme {
        Column(
            Modifier.background(NetstatColors.Screen).padding(CardInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Title, bare: nothing but the name and its count.
            NetstatSectionCard(title = "Headers", count = 2) {
                values.forEachIndexed { i, v -> row { KeyValueRow(name = "header-$i", value = v) } }
            }
            // Title with a 40dp tap target — the row's padding gets out of its way.
            NetstatSectionCard(
                title = "Parameters",
                count = 1,
                action = { CopyIconButton(contentDescription = "Copy", onClick = {}) },
            ) {
                row { KeyValueRow(name = "utm_source", value = "newsletter") }
            }
            // Title with a chip: inset like content, not like a tap target.
            NetstatSectionCard(
                title = "Upgrade request",
                count = null,
                leadingIcon = {
                    Icon(
                        Icons.Default.ArrowUpward,
                        contentDescription = null,
                        tint = RolePalette.Green.content,
                        modifier = Modifier.size(17.dp),
                    )
                },
                trailing = { Pill("GET") },
            ) {
                row { KeyValueRow(name = "connection", value = "Upgrade") }
            }
            // The TLS cards: rows under a title, like every other list.
            NetstatSectionCard(title = "Fingerprints") {
                row { KeyValueRow(name = "SHA-256", value = "AA:BB:CC:DD") }
            }
            NetstatSectionCard(
                title = "Certificate pinning",
                trailing = {
                    Pill("ENFORCED", RolePalette.Green)
                },
            ) {
                row { KeyValueRow(name = "leaf", value = "sha256/AAAA…") }
            }
            // 4b — a field group: same strip and rule, caps and no chrome, because the fields
            // were chosen when the screen was written.
            NetstatFieldGroupCard("Subject") {
                Text("CN = api.example.com", style = NetstatType.Value)
                Text("O = Example Ltd", style = NetstatType.Value)
            }
            // 4d — a tile: one block, so the caption stays inline and takes no rule.
            NetstatTileCard("Duration", trailing = { Text("p95", style = NetstatType.Meta) }) {
                Text("142 ms", style = NetstatType.Value)
            }
            // No header at all: both ends are rows, so no bottom air is added.
            NetstatRowsCard {
                row { KeyValueRow(name = "Protocol", value = "TLS 1.3") }
                row { KeyValueRow(name = "Cipher", value = "AES_128_GCM") }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun StatCellPreview() {
    NetstatTheme {
        StatRow(Modifier.padding(12.dp)) { cell ->
            StatCell(label = "Duration", value = "142", valueSuffix = "ms", modifier = cell)
            StatCell(
                label = "Opcode",
                value = "text",
                valueSuffix = "0x1",
                valueSuffixColor = NetstatColors.TextMuted,
                valueFontSize = 15.sp,
                modifier = cell,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun HeaderValueRowPreview() {
    NetstatTheme {
        Column(Modifier.background(NetstatColors.Card)) {
            HeaderValueRow("content-type", listOf("application/json"))
            HeaderValueRow("authorization", listOf(REDACTION_SENTINEL))
        }
    }
}

