package aam.netstat.internal.ui.mock

import aam.netstat.api.NetstatConfig
import aam.netstat.internal.data.TransactionRepository
import aam.netstat.internal.data.db.TransactionDetail
import aam.netstat.internal.export.HeaderParser
import aam.netstat.internal.export.decodeText
import aam.netstat.internal.mock.MockAction
import aam.netstat.internal.mock.MockFailure
import aam.netstat.internal.mock.MockForm
import aam.netstat.internal.mock.MockRule
import aam.netstat.internal.mock.MockState
import aam.netstat.internal.mock.MocksController
import aam.netstat.internal.mock.formOf
import aam.netstat.internal.mock.headerText
import aam.netstat.internal.mock.indentJson
import aam.netstat.internal.mock.repeatableHeaders
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

internal class MocksViewModel @Inject constructor(private val controller: MocksController) : ViewModel() {
    val state: StateFlow<MockState> = controller.state
    fun setActive(active: Boolean) = controller.setActive(active)
    fun setEnabled(id: String, enabled: Boolean) = controller.setEnabled(id, enabled)
    fun delete(id: String) = controller.delete(id)

    /** The rule whose deletion is being asked about. */
    var deleting: MockRule? by mutableStateOf(null)
}

/** Something a mock made from a captured call does not repeat. */
internal class MockNotice(val title: String, val text: String)

/** The longest body the editor puts in a text field; a longer one takes seconds to lay out. */
internal const val MAX_EDITABLE_CHARS = 20_000

internal class MockEditorViewModel @AssistedInject constructor(
    private val controller: MocksController,
    private val repository: TransactionRepository,
    private val config: NetstatConfig,
    @Assisted private val ruleId: String?,
    @Assisted private val transactionId: Long?,
) : ViewModel() {

    private val existing = ruleId?.let(controller::rule)

    /** One for as long as the editor is open, so that saving twice cannot make two rules. */
    private val id = existing?.id ?: UUID.randomUUID().toString()
    val isNew: Boolean = existing == null

    /** Compose state, not a flow: a text field fed a frame late loses its cursor. Null while loading. */
    var form: MockForm? by mutableStateOf(existing?.let(::formOf) ?: MockForm().takeIf { transactionId == null })
        private set

    /** What of the captured call could not be carried over. */
    var notices: List<MockNotice> by mutableStateOf(emptyList())
        private set

    /** Errors are shown from the first attempt to save, not while the form is still being filled. */
    var submitted: Boolean by mutableStateOf(false)
        private set

    var confirmDelete: Boolean by mutableStateOf(false)

    init {
        if (form == null && transactionId != null) viewModelScope.launch {
            val (filled, lost) = withContext(Dispatchers.IO) {
                repository.getTransactionDetail(transactionId).first()?.let(::fromCall) ?: (MockForm() to emptyList())
            }
            notices = lost
            form = filled
        }
    }

    fun edit(form: MockForm) {
        this.form = form
    }

    /** False when something has to be corrected first. */
    fun save(): Boolean {
        submitted = true
        val form = form?.takeIf { it.errors().isEmpty() } ?: return false
        controller.save(form.toRule(id, existing?.enabled ?: true))
        return true
    }

    val isActive: Boolean get() = controller.state.value.active

    fun activate() = controller.setActive(true)

    fun delete() {
        existing?.let { controller.delete(it.id) }
    }

    private fun fromCall(detail: TransactionDetail): Pair<MockForm, List<MockNotice>> {
        val request = detail.request ?: return MockForm() to emptyList()
        val condition = MockForm(
            method = request.method.uppercase(),
            host = request.host,
            path = request.path,
            operation = request.gqlOperationName.orEmpty(),
        )
        if (detail.transaction.status == "failed") {
            val error = detail.transaction.errorType
            val same = MockFailure.like(error)
            val failure = same ?: MockFailure.Dropped
            val lost = buildList {
                if (same == null) add("A mock cannot repeat ${error ?: "this error"}. The app would get \"${failure.label}\" instead.")
                val answered = detail.response?.statusCode ?: 0
                if (answered > 0) add("The server had answered $answered and the body broke off. A mock fails before any answer.")
            }
            return condition.copy(action = MockAction.Fail, failure = failure) to
                lost.map { MockNotice("Not the same failure", it) }
        }
        val response = detail.response ?: return condition to emptyList()

        val notices = mutableListOf<String>()
        val captured = HeaderParser.parseFlat(response.headers)
        val hidden = captured.filter { it.second == "**" }.map { it.first }.distinct()
        if (hidden.isNotEmpty()) notices += "Left out, since their values are hidden: ${hidden.joinToString()}."

        val bytes = response.bodyRef?.let(repository::getBodyBytes)
        val text = bytes?.let { decodeText(it, response.contentType, response.truncated) }
        when {
            bytes != null && text == null -> notices += "The body is not text, so it was not copied."
            response.truncated -> notices += "Only the first part of the body was kept. The app would get it cut off."
            response.bodyClosedAt != null -> notices += "The app did not read this body to its end, so it may be incomplete."
        }
        if (config.redactBodyFields.isNotEmpty() && text != null && "**" in text) {
            notices += "Hidden fields are ** in the body. Replace them if the app needs real values."
        }
        val indented = text?.takeIf { response.contentType.orEmpty().contains("json", ignoreCase = true) }
            ?.let(::indentJson)
            ?.takeIf { it.length <= MAX_EDITABLE_CHARS }
        return condition.copy(
            code = response.statusCode.toString(),
            headers = headerText(repeatableHeaders(captured)),
            body = indented ?: text.orEmpty(),
        ) to notices.map { MockNotice("Not the whole answer", it) }
    }

    @AssistedFactory
    interface Factory {
        fun create(ruleId: String?, transactionId: Long?): MockEditorViewModel
    }
}
