package aam.netstat.internal.ui.mock

import aam.netstat.internal.di.mockEditorFactory
import aam.netstat.internal.mock.MockAction
import aam.netstat.internal.mock.MockFailure
import aam.netstat.internal.mock.MockForm
import aam.netstat.internal.mock.MockForm.Field
import aam.netstat.internal.ui.common.BannerTone
import aam.netstat.internal.ui.common.LocalNetstatSnackbar
import aam.netstat.internal.ui.common.NetstatCardColumn
import aam.netstat.internal.ui.common.NetstatConfirmDialog
import aam.netstat.internal.ui.common.NetstatDetailScaffold
import aam.netstat.internal.ui.common.NetstatFieldGroupCard
import aam.netstat.internal.ui.common.NetstatMenuItem
import aam.netstat.internal.ui.common.NetstatOverflowAction
import aam.netstat.internal.ui.common.StateBanner
import aam.netstat.internal.ui.common.TogglePill
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.theme.MonoFamily
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/** One mock rule: which calls it catches, and what they get instead. */
@Composable
internal fun MockEditorScreen(
    ruleId: String?,
    transactionId: Long?,
    onBack: () -> Unit,
    viewModel: MockEditorViewModel = viewModel(factory = mockEditorFactory(ruleId, transactionId)),
) {
    val snackbar = LocalNetstatSnackbar.current
    val form = viewModel.form
    NetstatDetailScaffold(
        title = if (viewModel.isNew) "New mock" else "Mock",
        onBack = onBack,
        loading = form == null,
        actions = {
            TextButton(
                enabled = form != null,
                onClick = {
                    if (!viewModel.save()) {
                        snackbar.show("Some fields need correcting", showCheck = false)
                    } else {
                        if (viewModel.isActive) snackbar.show("Mock saved") else snackbar.show(
                            message = "Saved, but mocks are switched off",
                            actionLabel = "Turn on",
                            showCheck = false,
                            onAction = viewModel::activate,
                        )
                        onBack()
                    }
                },
            ) { Text("Save", style = NetstatType.Action.copy(fontSize = 14.sp, color = NetstatColors.Accent)) }
            if (!viewModel.isNew) {
                NetstatOverflowAction { dismiss ->
                    NetstatMenuItem(
                        text = "Delete",
                        icon = Icons.Default.Delete,
                        destructive = true,
                        onClick = { dismiss(); viewModel.confirmDelete = true },
                    )
                }
            }
        },
    ) { innerPadding ->
        if (form != null) {
            NetstatCardColumn(Modifier.padding(innerPadding).imePadding()) {
                viewModel.notices.forEach { StateBanner(BannerTone.Warning, title = "Not the whole answer", subtitle = it) }
                MockFormCards(form, if (viewModel.submitted) form.errors() else emptyMap(), viewModel::edit)
            }
        }
    }
    if (viewModel.confirmDelete) {
        NetstatConfirmDialog(
            title = "Delete this mock?",
            message = "Calls it caught will go to the server again. To stop it for a while, switch it off instead.",
            confirmLabel = "Delete",
            onConfirm = { viewModel.delete(); onBack() },
            onDismiss = { viewModel.confirmDelete = false },
        )
    }
}

private val METHODS = listOf("GET", "POST", "PUT", "PATCH", "DELETE")

@Composable
private fun MockFormCards(form: MockForm, errors: Map<Field, String>, onEdit: (MockForm) -> Unit) {
    NetstatFieldGroupCard("When a call is") {
        Choices(
            options = listOf<String?>(null) + (METHODS + listOfNotNull(form.method)).distinct(),
            selected = form.method,
            label = { it ?: "Any" },
            onSelect = { onEdit(form.copy(method = it)) },
        )
        Input("Host", form.host, "api.example.com", errors[Field.Host]) { onEdit(form.copy(host = it)) }
        Input("Path", form.path, "/api/v2/* (empty: any)", errors[Field.Path]) { onEdit(form.copy(path = it)) }
        Input("GraphQL operation", form.operation, "any") { onEdit(form.copy(operation = it)) }
    }
    NetstatFieldGroupCard("Then") {
        Choices(MockAction.entries, form.action, { it.label }) { onEdit(form.copy(action = it)) }
        when (form.action) {
            MockAction.Respond -> {
                Input("Status code", form.code, "200", errors[Field.Code], KeyboardType.Number) { onEdit(form.copy(code = it)) }
                if (form.body.length <= MAX_EDITABLE_CHARS) {
                    Input("Body", form.body, "empty", lines = 6) { onEdit(form.copy(body = it)) }
                } else {
                    LongBody(form.body, onClear = { onEdit(form.copy(body = "")) })
                }
                // Last: a real answer has dozens, and they would push the body off the screen.
                Input("Headers", form.headers, "Name: value", errors[Field.Headers], lines = 2) { onEdit(form.copy(headers = it)) }
            }
            MockAction.Fail -> Choices(MockFailure.entries, form.failure, { it.label }) { onEdit(form.copy(failure = it)) }
            MockAction.Delay -> Text("The call goes to the server, after the delay below.", style = NetstatType.Body)
        }
        Input("Delay, ms", form.delay, "0", errors[Field.Delay], KeyboardType.Number) { onEdit(form.copy(delay = it)) }
    }
}

/** A body too long for a text field: sent as it is, or replaced. */
@Composable
private fun LongBody(body: String, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Body", style = NetstatType.BannerSubtitle.copy(color = NetstatColors.TextMuted))
        Text(body.take(300) + "…", style = NetstatType.Meta, maxLines = 6)
        Text(
            "${formatSize(body.length.toLong())} is too long to edit here. It is sent as it is.",
            style = NetstatType.Body,
        )
        TogglePill("Write another body", active = false, onClick = onClear, height = 36.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            TogglePill(label(option), active = option == selected, onClick = { onSelect(option) }, height = 36.dp)
        }
    }
}

@Composable
private fun Input(
    label: String,
    value: String,
    hint: String,
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: Int = 1,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = NetstatType.BannerSubtitle.copy(color = NetstatColors.TextMuted))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = lines == 1,
            minLines = lines,
            textStyle = TextStyle(
                fontFamily = MonoFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = NetstatColors.TextPrimary,
            ),
            cursorBrush = SolidColor(NetstatColors.Accent),
            // Autocorrect turns a path or a field name into a word.
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = keyboard,
            ),
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = label
                if (error != null) error(error)
            },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(NetstatShapes.Field)
                        .background(NetstatColors.Field)
                        .then(if (error != null) Modifier.border(1.dp, NetstatColors.Error, NetstatShapes.Field) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (value.isEmpty()) Text(hint, style = NetstatType.Value.copy(fontSize = 13.sp, color = NetstatColors.TextFaint))
                    inner()
                }
            },
        )
        if (error != null) Text(error, style = NetstatType.Body.copy(fontSize = 12.sp, color = NetstatColors.Error))
    }
}
