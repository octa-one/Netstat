package aam.netstat.internal.ui.mock

import aam.netstat.internal.di.mocksFactory
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.mock.MockState
import aam.netstat.internal.mock.condition
import aam.netstat.internal.mock.effect
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.CardActionPadding
import aam.netstat.internal.ui.common.NetstatCard
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.Pill
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import aam.netstat.internal.ui.theme.NetstatType
import aam.netstat.internal.ui.theme.RolePalette
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
    MocksContent(state, onBack, onOpen, onAdd, viewModel::setActive, viewModel::setEnabled)
}

@Composable
private fun MocksContent(
    state: MockState,
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    onAdd: () -> Unit,
    onActive: (Boolean) -> Unit,
    onEnabled: (String, Boolean) -> Unit,
) {
    NetstatDetailScaffold(
        title = "Mocks",
        onBack = onBack,
        actions = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Default.Add, contentDescription = "New mock", tint = NetstatColors.TextSecondary)
            }
        },
    ) { innerPadding ->
        NetstatCardColumn(innerPadding = innerPadding) {
            if (state.rules.isEmpty()) {
                NetstatCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No mocks yet", style = NetstatType.CardTitle)
                    Text(
                        "Open a captured request and pick “Mock this response” in its menu, or start from an empty one with +.",
                        style = NetstatType.Body,
                    )
                }
                return@NetstatCardColumn
            }
            NetstatCard(Modifier.fillMaxWidth(), contentPadding = CardActionPadding) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use mocks", style = NetstatType.CardTitle)
                        Text(
                            if (state.active) "The first rule that fits a call is applied" else "Every call goes to the server",
                            style = NetstatType.BannerSubtitle.copy(color = NetstatColors.TextMuted),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.active,
                        onCheckedChange = onActive,
                        modifier = Modifier.semantics { contentDescription = "Use mocks" },
                    )
                }
            }
            state.rules.forEach { rule ->
                RuleCard(rule, dimmed = !state.active || !rule.enabled, onOpen = { onOpen(rule.id) }) { onEnabled(rule.id, it) }
            }
        }
    }
}

@Composable
private fun RuleCard(rule: MockRule, dimmed: Boolean, onOpen: () -> Unit, onEnabled: (Boolean) -> Unit) {
    NetstatCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = CardActionPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).alpha(if (dimmed) 0.5f else 1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                rule.operation?.let { Pill(it, RolePalette.Purple) }
                Text(rule.condition(), style = NetstatType.Value)
                Text(rule.effect(), style = NetstatType.Meta)
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = rule.enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = rule.condition() },
            )
        }
    }
}

/** Over the list while any rule can change a call: what is below may not be the server's. */
@Composable
internal fun MocksBanner(count: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    StateBanner(
        tone = BannerTone.Warning,
        title = if (count == 1) "1 mock is on" else "$count mocks are on",
        subtitle = "Some answers may not be the server's",
        icon = Icons.Default.TheaterComedy,
        modifier = modifier
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            .clip(NetstatShapes.Card)
            .clickable(onClickLabel = "Open mocks", onClick = onOpen),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE)
@Composable
private fun MocksPreview() {
    val rules = listOf(
        MockRule("1", "api.example.com", method = "GET", path = "/api/v2/feed", code = 503, delayMs = 1500),
        MockRule("2", "*", path = "/graphql", operation = "SignIn", failure = "timeout", enabled = false),
    )
    NetstatTheme { MocksContent(MockState(rules = rules), {}, {}, {}, {}, { _, _ -> }) }
}
