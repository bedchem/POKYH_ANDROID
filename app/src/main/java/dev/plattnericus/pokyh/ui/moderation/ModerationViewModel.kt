package dev.plattnericus.pokyh.ui.moderation

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.SseClient
import dev.plattnericus.pokyh.data.model.ApiStanding
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.state.ModerationState
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Keeps [ModerationState] current for the signed-in account: read when the app comes to the
 * foreground, then live through the account's stream (/sse/account) while it stays there, so a
 * warning, mute or ban shows within moments — Android has no push from POKYH. Confirming a
 * notice confirms it on every device of the account.
 */
@HiltViewModel
class ModerationViewModel @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val sseClient: SseClient,
) : ViewModel() {

    val standing: StateFlow<ApiStanding?> = ModerationState.standing
    val refusal: StateFlow<ModerationState.Refusal?> = ModerationState.refusal

    private var live: Job? = null
    private var account: String? = null

    /** The app is in the foreground: read the standing and follow it live. */
    fun start() {
        val session = appState.session.value ?: return
        if (account != session.username) {
            // Another account: nothing of the previous one stays on screen.
            ModerationState.clear()
            account = session.username
        }
        refresh()
        live?.cancel()
        live = viewModelScope.launch {
            // Without a token (offline, or the sign-in still on its way) it starts once there is one.
            appState.session.map { it?.username to it?.apiToken }.distinctUntilChanged().collectLatest { (_, token) ->
                if (token == null) return@collectLatest
                try {
                    sseClient.sseAccount(token).collect { ModerationState.take(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // The next start reads it again.
                }
            }
        }
    }

    /** The app went to the background. */
    fun stop() {
        live?.cancel()
        live = null
    }

    fun refresh() {
        viewModelScope.launch {
            runCatching { appState.withFreshApiToken { backendClient.standing(it) } }.getOrNull()?.let(ModerationState::take)
        }
    }

    fun confirm(id: String) {
        ModerationState.dropNotice(id)
        viewModelScope.launch {
            runCatching { appState.withFreshApiToken { backendClient.confirmStanding(listOf(id), it) } }
                .getOrNull()?.let(ModerationState::take)
        }
    }

    fun dismissRefusal() = ModerationState.dismissRefusal()
}
