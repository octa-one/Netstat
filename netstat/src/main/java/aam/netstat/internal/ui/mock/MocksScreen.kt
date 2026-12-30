package aam.netstat.internal.ui.mock

import aam.netstat.internal.di.mocksFactory
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.mock.MockState
import aam.netstat.internal.mock.condition
import aam.netstat.internal.mock.look
import aam.netstat.internal.ui.common.BannerToggle
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.CARD_PADDING
import aam.netstat.internal.ui.common.CardInset
import aam.netstat.internal.ui.common.LINE_GAP
import aam.netstat.internal.ui.common.MARK_PADDING
import aam.netstat.internal.ui.common.MARK_SIZE
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatEmptyHint
import aam.netstat.internal.ui.common.NetstatFab
import aam.netstat.internal.ui.common.NetstatFabRoom
import aam.netstat.internal.ui.common.NetstatMenu
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.entryQuietStyle
import aam.netstat.internal.ui.common.entryTitleStyle
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RoleColors
import aam.netstat.internal.ui.theme.RolePalette
import aam.netstat.internal.ui.theme.SectionLabel
import aam.netstat.internal.ui.theme.methodColors
import aam.netstat.internal.ui.theme.statusColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

/** The mock rules of this device: the switch over all of them, then each with its own. */
@Composable
internal fun MocksScreen(
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    onAdd: () -> Unit,
    viewModel: MocksViewModel = viewModel(factory = mocksFactory()),
) {
    val state by viewModel.state.collectAsState()
    MocksContent(state, onBack, onOpen, onAdd, viewModel::setActive, viewModel::setEnabled) { viewModel.deleting = it }
    viewModel.deleting?.let { rule ->
        DeleteMockDialog(onConfirm = { viewModel.delete(rule.id) }, onDismiss = { viewModel.deleting = null })
    }
}

@Composable
private fun MocksContent(
    state: MockState,
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    onAdd: () -> Unit,
    onActive: (Boolean) -> Unit,
    onEnabled: (String, Boolean) -> Unit,
    onDelete: (MockRule) -> Unit,
) {
    NetstatDetailScaffold(
        title = "Mocks",
        onBack = onBack,
        snackbarModifier = Modifier.padding(bottom = 84.dp),
    ) { innerPadding ->
        // Padded here, not in the list, so that the button keeps clear of a cutout at the side too.
        Box(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            if (state.rules.isEmpty()) {
                NetstatEmptyHint(
                    icon = Icons.Default.TheaterComedy,
                    title = "No mocks yet",
                    body = "Open a captured request and pick “Mock this response” in its menu, or start from an empty one with +.",
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                MocksList(state, onOpen, onActive, onEnabled, onDelete)
            }
            NetstatFab(Icons.Default.Add, "New mock", onAdd, Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun MocksList(
    state: MockState,
    onOpen: (id: String) -> Unit,
    onActive: (Boolean) -> Unit,
    onEnabled: (String, Boolean) -> Unit,
    onDelete: (MockRule) -> Unit,
) {
    NetstatCardColumn {
        // Over every rule, so it must not look like one of them: the banner of the list, with a switch.
        StateBanner(
            tone = if (state.inForce > 0) BannerTone.Warning else BannerTone.Neutral,
            title = "Use mocks",
            subtitle = when {
                state.inForce > 0 -> "Some answers may not be real"
                state.active -> "No rule is on"
                else -> "Every call goes to the server"
            },
            icon = Icons.Default.TheaterComedy,
            toggle = BannerToggle(state.active, onActive),
        )
        // The order matters, so it is said where the order is seen.
        Row(Modifier.fillMaxWidth().padding(start = CARD_PADDING, end = CardInset, top = 10.dp)) {
            SectionLabel("Rules", Modifier.weight(1f))
            Text("First match wins", style = NetstatType.BannerSubtitle.copy(color = NetstatColors.TextMuted))
        }
        state.rules.forEach { rule ->
            RuleItem(rule, inUse = state.active, onOpen = { onOpen(rule.id) }, onDelete = { onDelete(rule) }) { onEnabled(rule.id, it) }
        }
        Spacer(Modifier.height(NetstatFabRoom))
    }
}

/** A rule's card; a long press opens its menu, as on the main list. */
@Composable
private fun RuleItem(rule: MockRule, inUse: Boolean, onOpen: () -> Unit, onDelete: () -> Unit, onEnabled: (Boolean) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        RuleCard(rule, inUse, onOpen, onMenu = { menuOpen = true }, onEnabled)
        NetstatMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            NetstatMenuItem("Delete", { menuOpen = false; onDelete() }, icon = Icons.Outlined.Delete, destructive = true)
        }
    }
}

/**
 * Reads as the card of the call it catches on the main list, and then as what that call gets:
 * "GET → 503". The answer is a chip as well, since it is the other thing rules are told apart by.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(rule: MockRule, inUse: Boolean, onOpen: () -> Unit, onMenu: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val look = remember(rule) { rule.look() }
    // The marks stand out by their own padding. Not by an offset: the fade of a rule that is off cuts
    // what is drawn outside its column. Facts pushed to a line of their own start on this edge as well.
    val text = Modifier.padding(start = MARK_PADDING)
    NetstatCard(
        Modifier.fillMaxWidth(),
        onClick = onOpen,
        onLongClick = onMenu,
        onLongClickLabel = "More actions",
        // As on the main list, except at the end, where the switches line up with the banner's.
        contentPadding = PaddingValues(
            start = CARD_PADDING - MARK_PADDING,
            end = CardInset,
            top = CARD_PADDING - MARK_PADDING,
            bottom = CARD_PADDING - MARK_PADDING,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).alpha(if (inUse && rule.enabled) 1f else 0.5f)) {
                // Wraps rather than cuts: a failure's name and a delay do not fit beside a switch.
                FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Mark(look.type, if (rule.operation != null) RolePalette.Purple else methodColors(rule.method))
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = NetstatColors.TextMuted,
                        modifier = Modifier.padding(start = 6.dp).size(14.dp),
                    )
                    look.answer?.let { Mark(it, statusColors(rule.code, if (rule.code == null) "failed" else "complete"), Modifier.padding(start = 6.dp)) }
                    if (look.facts.isNotEmpty()) Text(look.facts, style = entryQuietStyle(), modifier = text)
                }
                Spacer(Modifier.height(8.dp))
                Text(look.title, style = entryTitleStyle(), modifier = text)
                Spacer(Modifier.height(LINE_GAP))
                Text(look.place, style = entryQuietStyle(), modifier = text)
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = rule.enabled,
                onCheckedChange = onEnabled,
                // Faded while no rule is used, so that "on" does not claim to do anything; it still works.
                modifier = Modifier.semantics { contentDescription = rule.condition() }.alpha(if (inUse) 1f else 0.5f),
            )
        }
    }
}

@Composable
private fun Mark(text: String, role: RoleColors, modifier: Modifier = Modifier) =
    Pill(text, role, modifier, fontSize = MARK_SIZE, horizontal = MARK_PADDING)

private val previewRules = listOf(
    MockRule("1", "api.example.com", method = "GET", path = "/api/v2/feed", code = 200, body = "x".repeat(292)),
    MockRule("2", "api.example.com", method = "DELETE", path = "/api/v2/cart/items/4815162342", code = 503, delayMs = 1500),
    MockRule("3", "*", path = "/graphql", operation = "SignIn", failure = "timeout", enabled = false),
    MockRule("4", "cdn.example.com", delayMs = 800),
)

@Composable
private fun Mocks(active: Boolean, dark: Boolean = false, rules: List<MockRule> = previewRules) = NetstatTheme(darkTheme = dark) {
    MocksContent(MockState(active, rules), {}, {}, {}, {}, { _, _ -> }, {})
}

@Preview(widthDp = 360, heightDp = 660)
@Composable
private fun MocksPreview() = Mocks(active = true)

@Preview(widthDp = 360, heightDp = 660)
@Composable
private fun MocksOffPreview() = Mocks(active = false)

@Preview(widthDp = 360, heightDp = 660)
@Composable
private fun MocksDarkPreview() = Mocks(active = true, dark = true)

@Preview(widthDp = 360, heightDp = 660)
@Composable
private fun NoMocksPreview() = Mocks(active = true, rules = emptyList())

@Preview(widthDp = 320, heightDp = 800, fontScale = 1.3f)
@Composable
private fun MocksLargeFontPreview() = Mocks(active = true)
