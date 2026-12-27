package dev.plattnericus.pokyh.ui.mensa

import dev.plattnericus.pokyh.state.Feedback
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.mensa.ChatFailure
import dev.plattnericus.pokyh.core.mensa.ChatMessage
import dev.plattnericus.pokyh.core.mensa.MensaChat
import dev.plattnericus.pokyh.core.mensa.MensaRequestRules
import dev.plattnericus.pokyh.core.mensa.MensaRequests
import dev.plattnericus.pokyh.data.model.MensaRequest
import dev.plattnericus.pokyh.data.model.MensaRequestFields
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The page of a school without a menu: the form, what was sent, and taking it back. */
@HiltViewModel
class MensaRequestViewModel @Inject constructor(
    private val appState: AppState,
    private val requests: MensaRequests,
    private val chat: MensaChat,
) : ViewModel() {

    data class Form(
        val fields: MensaRequestFields = MensaRequestFields(),
        /** Changing what was sent. */
        val editing: Boolean = false,
        val busy: Boolean = false,
        val problem: MensaRequests.SendProblem? = null,
    )

    val requestUi: StateFlow<MensaRequests.UiState> = requests.ui

    private val _form = MutableStateFlow(Form())
    val form: StateFlow<Form> = _form.asStateFlow()

    init {
        // Again once the sign-in behind a stored session has its token.
        viewModelScope.launch {
            appState.session.map { it?.username to (it?.apiToken != null) }.distinctUntilChanged().collect { (user, signedIn) ->
                if (user != null && signedIn) requests.load()
            }
        }
    }

    init {
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { requests.load() } }
    }

    /** What was wrong goes away once it is being fixed. */
    fun type(fields: MensaRequestFields) = _form.update {
        it.copy(
            fields = MensaRequestFields(
                link = MensaRequestRules.cut(fields.link, MensaRequestRules.MAX_LINK),
                canteen = MensaRequestRules.cut(fields.canteen, MensaRequestRules.MAX_CANTEEN),
                place = MensaRequestRules.cut(fields.place, MensaRequestRules.MAX_PLACE),
                note = MensaRequestRules.cut(fields.note, MensaRequestRules.MAX_NOTE),
            ),
            problem = null,
        )
    }

    fun edit(request: MensaRequest) {
        _form.value = Form(fields = request.fields, editing = true)
    }

    fun stopEditing() = _form.update { it.copy(editing = false, problem = null) }

    fun submit() = work {
        val changing = _form.value.editing
        val problem = requests.send(_form.value.fields)
        if (problem == null) Feedback.done { if (changing) it.saved else it.requestSent }
        _form.update { it.copy(problem = problem, editing = it.editing && problem != null) }
    }

    fun withdraw() = work {
        if (requests.withdraw()) {
            chat.forget()
            _form.value = Form(busy = true)
            Feedback.done { it.requestWithdrawn }
        } else {
            _form.update { it.copy(problem = MensaRequests.SendProblem.Failed) }
        }
    }

    private fun work(block: suspend () -> Unit) {
        if (_form.value.busy) return
        _form.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _form.update { it.copy(busy = false) }
            }
        }
    }
}

/** The chat with the team. */
@HiltViewModel
class MensaChatViewModel @Inject constructor(private val chat: MensaChat) : ViewModel() {
    val ui: StateFlow<MensaChat.UiState> = chat.ui

    data class Composer(
        val draft: String = "",
        val editing: ChatMessage? = null,
        /** Why the last change of a message wasn't saved. */
        val editFailure: ChatFailure? = null,
    )

    private val _composer = MutableStateFlow(Composer())
    val composer: StateFlow<Composer> = _composer.asStateFlow()

    /** While the page shows. */
    suspend fun follow() = chat.follow()

    fun reload() {
        viewModelScope.launch { chat.load() }
    }

    fun type(text: String) {
        _composer.update { it.copy(draft = MensaRequestRules.cut(text, MensaRequestRules.MAX_MESSAGE)) }
        if (text.isNotBlank()) viewModelScope.launch { chat.typed() }
    }

    fun edit(message: ChatMessage) {
        _composer.value = Composer(draft = message.text.orEmpty(), editing = message)
    }

    fun stopEditing() {
        _composer.value = Composer()
    }

    fun submit() {
        val now = _composer.value
        if (MensaRequestRules.message(now.draft) == null) return
        if (now.editing == null) _composer.value = Composer()
        viewModelScope.launch {
            if (now.editing == null) {
                chat.send(now.draft)
            } else {
                val failure = chat.edit(now.editing.id, now.draft)
                if (failure == null) _composer.value = Composer() else _composer.update { it.copy(editFailure = failure) }
            }
        }
    }

    fun retry(message: ChatMessage) {
        viewModelScope.launch { chat.send(message.text.orEmpty(), retrying = message.id) }
    }
}
