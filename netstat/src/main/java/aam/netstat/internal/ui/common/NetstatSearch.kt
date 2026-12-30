package aam.netstat.internal.ui.common

import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpInt
import kotlinx.coroutines.flow.first

@Composable
internal fun NetstatSearchLayer(
    expanded: Boolean,
    onExpand: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    bar: @Composable (FocusRequester) -> Unit,
) {
    val progressState = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "searchExpansion",
    )
    val progress by progressState
    val focusRequester = remember { FocusRequester() }
    // Focus follows the user opening the card, not the card being open: a screen that comes back
    // with search already up — Back from a detail screen, a rotation — must not raise the keyboard
    // over the results the user was reading. So only a closed → open change seen here takes focus.
    // A plain remember on purpose: focus is momentary chrome, and a fresh composition is "not
    // opened here" by definition.
    var lastExpanded by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        val opened = expanded && !lastExpanded
        lastExpanded = expanded
        if (opened) {
            snapshotFlow { progressState.value }.first { it == 1f }
            focusRequester.requestFocus()
        }
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomEnd) {
        SearchMorph(
            progress = progress,
            onExpand = onExpand,
            contentDescription = contentDescription,
            focusRequester = focusRequester,
            bar = bar,
        )
    }
}

@Composable
private fun SearchMorph(
    progress: Float,
    onExpand: () -> Unit,
    contentDescription: String,
    focusRequester: FocusRequester,
    bar: @Composable (FocusRequester) -> Unit,
) {
    val icon: @Composable () -> Unit = {
        Icon(
            Icons.Default.Search,
            contentDescription = contentDescription,
            tint = NetstatColors.OnAccentFill,
            modifier = Modifier.size(24.dp).graphicsLayer { alpha = 1f - progress },
        )
    }
    val barOrNothing: @Composable () -> Unit = {
        if (progress > 0f) {
            Box(Modifier.graphicsLayer { alpha = progress }) { bar(focusRequester) }
        }
    }
    Layout(
        contents = listOf(icon, barOrNothing),
        modifier = Modifier
            .padding(
                start = SearchCardInset,
                end = lerpDp(FabEndInset, SearchCardInset, progress),
                bottom = FabBottomInset,
            )
            .shadow(lerpDp(6.dp, 12.dp, progress), NetstatShapes.Floating)
            .clip(NetstatShapes.Floating)
            .background(lerpColor(NetstatColors.AccentFill, NetstatColors.Screen, progress))
            .then(if (progress == 0f) Modifier.clickable(onClick = onExpand) else Modifier),
    ) { measurables, constraints ->
        val fabPx = FabSize.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else fabPx
        val iconPlaceable = measurables[0].first().measure(Constraints())
        val barPlaceable = measurables[1].firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width))
        val layoutWidth = lerpInt(fabPx, width, progress)
        val layoutHeight = lerpInt(fabPx, barPlaceable?.height ?: fabPx, progress)
        layout(layoutWidth, layoutHeight) {
            barPlaceable?.place(layoutWidth - barPlaceable.width, layoutHeight - barPlaceable.height)
            iconPlaceable.place(
                layoutWidth - fabPx + (fabPx - iconPlaceable.width) / 2,
                layoutHeight - fabPx + (fabPx - iconPlaceable.height) / 2,
            )
        }
    }
}

/**
 * A screen's one main action, where the search button is on the others: same corner, height and look.
 * [showLabel] says it in words too, for the button a form must not be left without: Save.
 *
 * What scrolls under it ends with [NetstatFabRoom], so that nothing stays covered.
 */
@Composable
internal fun NetstatFab(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
) {
    Row(
        modifier = modifier
            .aboveSystemBottom()
            .padding(end = FabEndInset, bottom = FabBottomInset)
            .shadow(6.dp, NetstatShapes.Floating)
            .clip(NetstatShapes.Floating)
            .background(NetstatColors.AccentFill)
            .clickable(role = Role.Button, onClick = debounced(onClick))
            .height(FabSize)
            .padding(start = 16.dp, end = if (showLabel) 20.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            icon,
            contentDescription = label.takeUnless { showLabel },
            tint = NetstatColors.OnAccentFill,
            modifier = Modifier.size(24.dp),
        )
        if (showLabel) Text(label, style = NetstatType.Action.copy(fontSize = 15.sp, color = NetstatColors.OnAccentFill))
    }
}

/** Ends a [NetstatCardColumn] under a [NetstatFab]; the column's own end is the rest of the height. */
internal val NetstatFabRoom = 46.dp

@Composable
internal fun NetstatSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onSubmit: (String) -> Unit = {},
    onFocusChanged: (Boolean) -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = NetstatColors.TextTertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = NetstatType.Value.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(NetstatColors.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        onFocusChanged(it.isFocused)
                    },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(placeholder, style = NetstatType.Hint)
                        inner()
                    }
                },
            )
            trailing()
            Spacer(Modifier.width(4.dp))
            SearchIconButton(
                icon = Icons.Default.Close,
                description = "Close search",
                onClick = onClose,
                size = 36.dp,
                iconSize = 19.dp,
            )
        }
        footer()
    }
}

@Composable
internal fun SearchIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 17.dp,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = NetstatColors.TextSecondary, modifier = Modifier.size(iconSize))
    }
}

private val FabSize = 56.dp
private val SearchCardInset = 12.dp
private val FabEndInset = 16.dp
private val FabBottomInset = 20.dp

/**
 * What a [NetstatFab] takes of the bottom, with a gap above it. A form ends its viewport this much
 * higher while the keyboard is up, or the button would lie on the field being typed in.
 */
internal val NetstatFabReach = FabBottomInset + FabSize + 8.dp

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun NetstatSearchLayerPreview() {
    NetstatTheme {
        Column {
            NetstatSearchLayer(
                expanded = false,
                onExpand = {},
                contentDescription = "Search requests",
            ) { }
            NetstatSearchLayer(
                expanded = true,
                onExpand = {},
                contentDescription = "Search requests",
            ) { focusRequester ->
                NetstatSearchBar(
                    query = "user",
                    onQueryChange = {},
                    placeholder = "Search requests",
                    onClose = {},
                    focusRequester = focusRequester,
                )
            }
        }
    }
}
