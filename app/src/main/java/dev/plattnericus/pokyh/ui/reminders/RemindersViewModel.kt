package dev.plattnericus.pokyh.ui.reminders

import dev.plattnericus.pokyh.core.status.NetworkMonitor
import dev.plattnericus.pokyh.state.Feedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.SseClient
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.BackendStatus
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.sync.Outbox
import dev.plattnericus.pokyh.data.sync.OutboxItem
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.CommentOutcome
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/**
 * RemindersView.swift, ported. Backend-only feature (empty-session/no-class states are handled
 * by [dev.plattnericus.pokyh.ui.components.BackendUnavailableView] / the "Keine Klasse" empty
 * state in the screen). [UserSession.classId] already carries the POKYH class id resolved at
 * login, so unlike the iOS source (which re-fetches `myClass` here) this skips straight to
 * loading reminders for it. Loads once via [BackendClient.reminders], then keeps it live via
 * [SseClient.sseReminders]; if that stream never connects (or drops for good) the last
 * successfully fetched list just stays on screen — [refresh] is the manual fallback.
 */
@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val sseClient: SseClient,
    private val notifications: PokyhNotifications,
    private val offlineStore: OfflineStore,
    private val outbox: Outbox,
    private val network: NetworkMonitor,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val reminders: List<ApiReminder> = emptyList(),
        val submitting: Boolean = false,
        val addError: String? = null,
        /** May delete anyone's reminder (moderation). */
        val isAdmin: Boolean = false,
        val stableUid: String? = null,
        /** Signed in offline and [reminders] is the copy stored on this device (read-only). */
        val offlineCopy: Boolean = false,
        /** Signed in offline: new Erinnerungen go to the outbox instead of the server. */
        val offline: Boolean = false,
        /** Created without a connection, not sent yet. */
        val pending: List<OutboxItem> = emptyList(),
    )

    val session: StateFlow<UserSession?> = appState.session
    val backendStatus: StateFlow<BackendStatus> = appState.backendStatus

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var streamJob: Job? = null

    init {
        viewModelScope.launch {
            combine(appState.session, appState.isOffline) { s, offline -> s to offline }.distinctUntilChanged { a, b ->
                a.first?.username == b.first?.username && a.first?.apiToken == b.first?.apiToken && a.first?.classId == b.first?.classId &&
                    (a.second == b.second || b.first?.apiToken != null)
            }.collectLatest { (s, _) ->
                streamJob?.cancel()
                val token = s?.apiToken
                val classId = s?.classId
                if (token == null || classId == null) {
                    // Offline session (no token, no class id in the snapshot): show what this
                    // device stored last time, if anything.
                    val stored = if (s != null && appState.onStoredCopy) {
                        offlineStore.peek(cacheKey(s.username), ListSerializer(ApiReminder.serializer()))
                    } else {
                        null
                    }
                    _ui.update {
                        UiState(
                            loading = stored == null && token == null && appState.catchingUp.value,
                            reminders = stored?.value.orEmpty(),
                            offlineCopy = stored != null,
                            offline = s != null && token == null && appState.onStoredCopy,
                            pending = it.pending,
                        )
                    }
                    return@collectLatest
                }
                _ui.update { it.copy(offline = false) }
                streamJob = launch { runFor(classId, token) }
            }
        }
    }

    init {
        // Queued Erinnerungen for this account; when one leaves the queue it was sent, so reload to
        // show the server's copy in its place.
        viewModelScope.launch {
            combine(outbox.pending, appState.session) { items, s ->
                val user = s?.username?.trim()?.lowercase()
                items.filter { it.kind == OutboxItem.Kind.Reminder && it.username == user }
            }.collect { mine ->
                val sentSome = mine.size < _ui.value.pending.size
                _ui.update { it.copy(pending = mine) }
                if (sentSome) refresh()
            }
        }
    }

    init {
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { refresh() } }
    }

    fun deletePending(item: OutboxItem) = outbox.remove(item.id)

    private fun cacheKey(username: String) = "reminders-${username.lowercase()}"

    private suspend fun store(list: List<ApiReminder>) {
        val username = appState.session.value?.username ?: return
        offlineStore.save(cacheKey(username), list, ListSerializer(ApiReminder.serializer()))
    }

    private suspend fun runFor(classId: String, token: String) {
        load(classId, token)
        sseClient.sseReminders(classId, token)
            .catch { /* stream dropped for good — last loaded list stays, user can pull to refresh */ }
            .collect { list ->
                _ui.update { it.copy(loading = false, error = null, reminders = list, offlineCopy = false) }
                remind(list)
                store(list)
            }
    }

    private suspend fun remind(list: List<ApiReminder>) {
        notifications.scheduleReminders(list, appState.session.value?.username ?: return)
    }

    private var aheadJob: Job? = null

    /** The comments of what is due next, before one of them is opened: one after the other, once the list stands; not while data is saved. */
    private fun readCommentsAhead(list: List<ApiReminder>, classId: String, token: String) {
        aheadJob?.cancel()
        if (network.savesData) return
        aheadJob = viewModelScope.launch {
            delay(AHEAD_WAIT_MS)
            for (reminder in visibleReminders(list).take(AHEAD)) {
                runCatching { backendClient.readReminderCommentsAhead(classId, reminder.id, token) }.onFailure { return@launch }
            }
        }
    }

    private var adminAsked = false

    fun clearAddError() = _ui.update { it.copy(addError = null) }

    private suspend fun load(classId: String, token: String) {
        // What this phone kept, at once; the server's list replaces it.
        val user = session.value?.username
        val stored = if (user != null && _ui.value.reminders.isEmpty()) offlineStore.peek(cacheKey(user), ListSerializer(ApiReminder.serializer()))?.value else null
        _ui.update { it.copy(reminders = stored ?: it.reminders, loading = stored == null && it.reminders.isEmpty(), error = null, stableUid = session.value?.stableUid) }
        if (!adminAsked) {
            adminAsked = true
            viewModelScope.launch { runCatching { backendClient.me(token) }.onSuccess { me -> _ui.update { it.copy(isAdmin = me.isAdmin) } } }
        }
        runCatching { backendClient.reminders(classId, token) }
            .onSuccess { list ->
                _ui.update { it.copy(loading = false, error = null, reminders = list, offlineCopy = false) }
                readCommentsAhead(list, classId, token)
                remind(list)
                store(list)
            }
            .onFailure { e ->
                if (_ui.value.reminders.isNotEmpty()) Feedback.storedCopyStoodIn()
                _ui.update { it.copy(loading = false, error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError) }
            }
    }

    val blockedPeople = appState.blockedPeople

    fun blockPerson(reminder: ApiReminder) = appState.blockPerson(reminder.createdBy, reminder.createdByUsername.ifEmpty { reminder.createdByName })

    /** Reports the reminder itself, or the person who wrote it, to the moderators and says how it went. */
    suspend fun report(reminder: ApiReminder, category: String, reason: String, person: Boolean): CommentOutcome {
        val s = appState.session.value
        val token = s?.apiToken ?: return CommentOutcome.Failed
        val classId = s.classId ?: return CommentOutcome.Failed
        return CommentOutcome.of(runCatching { backendClient.reportReminder(classId, reminder.id, category, reason, person, token) })
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun pull() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                appState.reconnect()
                val s = session.value
                val token = s?.apiToken
                val classId = s?.classId
                if (token != null && classId != null) load(classId, token)
            } finally {
                _refreshing.value = false
            }
        }
    }

    /** Retry button — the manual fallback for a dead SSE stream. */
    fun refresh() {
        viewModelScope.launch {
            appState.reconnect()
            val s = session.value ?: return@launch
            load(s.classId ?: return@launch, s.apiToken ?: return@launch)
        }
    }

    fun addReminder(title: String, body: String, remindAt: String, onDone: () -> Unit) {
        val s = session.value ?: return
        if (title.isBlank()) return
        val token = s.apiToken
        if (token == null) {
            // No server to send it to (offline session): queue it; the class id is taken from the
            // real session when it goes out.
            if (!appState.onStoredCopy) return
            outbox.enqueue(OutboxItem.Kind.Reminder, s.username, title, body, remindAt)
            onDone()
            Feedback.info { it.queued }
            return
        }
        val classId = s.classId ?: return
        viewModelScope.launch {
            _ui.update { it.copy(submitting = true, addError = null) }
            val failure = runCatching { backendClient.createReminder(classId, title, body, remindAt, token) }
                .exceptionOrNull()
            // The connection dropped mid-request: don't lose what was typed.
            if (failure is AppError && failure.isNetwork) {
                outbox.enqueue(OutboxItem.Kind.Reminder, s.username, title, body, remindAt)
            } else if (failure != null) {
                // Refused: the sheet stays open with what was typed, and says so (as the web).
                _ui.update { it.copy(submitting = false, addError = failure.message?.takeIf { m -> m.isNotBlank() } ?: dev.plattnericus.pokyh.core.i18n.I18n.s.tasks.saveFailed) }
                return@launch
            }
            _ui.update { it.copy(submitting = false) }
            onDone()
            if (failure == null) Feedback.done { it.reminderAdded } else Feedback.info { it.queued }
            load(classId, token)
        }
    }

    /** Saves a change (its creator, or an admin); the class sees it through the live stream. */
    fun edit(reminder: ApiReminder, title: String, body: String, remindAt: String, onDone: () -> Unit) {
        val s = session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        viewModelScope.launch {
            _ui.update { it.copy(submitting = true, addError = null) }
            runCatching { backendClient.editReminder(classId, reminder.id, title, body, remindAt, token) }
                .onSuccess { updated ->
                    _ui.update { it.copy(submitting = false, reminders = it.reminders.map { r -> if (r.id == updated.id) updated else r }) }
                    onDone()
                    Feedback.done { it.saved }
                    load(classId, token)
                }
                .onFailure { e -> _ui.update { it.copy(submitting = false, addError = e.message?.takeIf { m -> m.isNotBlank() } ?: dev.plattnericus.pokyh.core.i18n.I18n.s.tasks.saveFailed) } }
        }
    }

    fun delete(reminder: ApiReminder) {
        val s = session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        // Optimistic removal so the swipe-dismiss doesn't snap back while the request is in flight.
        _ui.update { it.copy(reminders = it.reminders.filterNot { r -> r.id == reminder.id }) }
        viewModelScope.launch {
            runCatching { backendClient.deleteReminder(classId, reminder.id, token) }
                .onSuccess { Feedback.done { it.deleted } }
                .onFailure { e ->
                    // Didn't go: it comes back, also where the list can't be read again to say so.
                    _ui.update { st -> if (st.reminders.any { it.id == reminder.id }) st else st.copy(reminders = st.reminders + reminder) }
                    Feedback.failed(e) { it.notDeleted }
                }
            load(classId, token)
        }
    }
}

/** The comments of so many reminders are read ahead, and how long the list stands first. */
private const val AHEAD = 5
private const val AHEAD_WAIT_MS = 500L
