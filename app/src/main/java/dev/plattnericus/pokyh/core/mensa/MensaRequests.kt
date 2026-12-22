package dev.plattnericus.pokyh.core.mensa

import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.MensaChatSummary
import dev.plattnericus.pokyh.data.model.MensaRequestFields
import dev.plattnericus.pokyh.data.model.MensaRequestState
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The account's request for its school's canteen (one per account; sending again changes it),
 * kept per account and school so the page opens with it at once. As iOS' `MensaRequests`.
 */
@Singleton
class MensaRequests @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val offlineStore: OfflineStore,
) {
    data class UiState(
        val state: MensaRequestState? = null,
        /** Nothing to show: no stored copy, and the server didn't answer. */
        val unavailable: Boolean = false,
        val loading: Boolean = false,
    )

    enum class SendProblem { BadLink, Empty, HasMenu, Failed }

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var shownFor = ""

    private fun ownerOf(s: UserSession) = "${s.username.lowercase()}-${s.schoolRef.loginName}"
    private fun key(s: UserSession) = "mensarequest-${ownerOf(s)}"

    private suspend fun keep(new: MensaRequestState, s: UserSession) {
        if (ownerOf(s) != shownFor) return
        _ui.update { it.copy(state = new, unavailable = false) }
        offlineStore.save(key(s), new, MensaRequestState.serializer())
        // The school got a menu since: the plan replaces the page.
        if (new.hasMenu) backendClient.menuAppeared()
    }

    suspend fun load() {
        val s = appState.session.value ?: return
        if (shownFor != ownerOf(s)) {
            // Another account starts from its own copy.
            shownFor = ownerOf(s)
            _ui.value = UiState(state = offlineStore.peek(key(s), MensaRequestState.serializer())?.value)
        }
        _ui.update { it.copy(loading = true) }
        try {
            keep(appState.withFreshApiToken { backendClient.mensaRequest(it) }, s)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _ui.update { it.copy(unavailable = it.state == null) }
        } finally {
            _ui.update { it.copy(loading = false) }
        }
    }

    /** Sends or changes it; what went wrong, or null. */
    suspend fun send(fields: MensaRequestFields): SendProblem? {
        when (MensaRequestRules.problem(fields)) {
            MensaRequestRules.Problem.Link -> return SendProblem.BadLink
            MensaRequestRules.Problem.Empty -> return SendProblem.Empty
            null -> Unit
        }
        val s = appState.session.value ?: return SendProblem.Failed
        return try {
            keep(appState.withFreshApiToken { backendClient.sendMensaRequest(fields, it) }, s)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppError) {
            when {
                e.code == "invalid_link" -> SendProblem.BadLink
                e.httpCode == 422 -> SendProblem.Empty
                e.httpCode == 409 -> SendProblem.HasMenu.also { backendClient.menuAppeared() }
                else -> SendProblem.Failed
            }
        } catch (_: Exception) {
            SendProblem.Failed
        }
    }

    /** Takes it back, and the conversation with it; false when that didn't work. */
    suspend fun withdraw(): Boolean {
        val s = appState.session.value ?: return false
        try {
            appState.withFreshApiToken { backendClient.withdrawMensaRequest(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        _ui.value.state?.let { keep(it.copy(request = null, chat = null), s) }
        return true
    }

    /** The chat changed what is unread: read there, or something new arrived. */
    suspend fun chatStands(unread: Int, messages: Int) {
        val s = appState.session.value ?: return
        val now = _ui.value.state?.takeIf { it.request != null } ?: return
        val chat = (now.chat ?: MensaChatSummary()).copy(unread = unread, messages = messages)
        if (chat != now.chat) keep(now.copy(chat = chat), s)
    }
}
