package dev.plattnericus.pokyh.ui.reminders

import dev.plattnericus.pokyh.state.Pull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.SseClient
import dev.plattnericus.pokyh.data.model.ApiComment
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.BackendStatus
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.CommentOutcome
import dev.plattnericus.pokyh.ui.components.CommentUiItem
import dev.plattnericus.pokyh.ui.components.PENDING_COMMENT_PREFIX
import dev.plattnericus.pokyh.ui.components.withBrokenHeart
import dev.plattnericus.pokyh.ui.components.withEmoji
import dev.plattnericus.pokyh.ui.components.withHeart
import dev.plattnericus.pokyh.ui.components.withMarksOf
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ReminderDetailView.swift, ported. iOS receives the already-loaded `ApiReminder` + `classId`
 * straight from `RemindersView`'s `NavigationLink`; the Android nav graph only carries the
 * `reminderId` string arg (see `PokyhDestinations.REMINDER_DETAIL`), so this re-derives both from
 * [BackendClient.reminders] (there is no single-reminder GET) and keeps them live via
 * [SseClient.sseReminders] / [SseClient.sseReminderComments].
 */
@HiltViewModel
class ReminderDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val sseClient: SseClient,
) : ViewModel() {

    private val reminderId: String = checkNotNull(savedStateHandle["reminderId"])

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val reminder: ApiReminder? = null,
        val comments: List<CommentUiItem> = emptyList(),
        val currentUserId: String = "",
        val isAdmin: Boolean = false,
    )

    val session: StateFlow<UserSession?> = appState.session
    val backendStatus: StateFlow<BackendStatus> = appState.backendStatus

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var streamJob: Job? = null

    init {
        viewModelScope.launch {
            appState.session.collectLatest { s ->
                streamJob?.cancel()
                val token = s?.apiToken
                val classId = s?.classId
                if (token == null) {
                    // The sign-in is still on its way: the page keeps loading instead of standing empty.
                    _ui.value = UiState(loading = appState.isConnecting)
                    appState.awaitApiToken()
                    _ui.update { it.copy(loading = false) }
                    return@collectLatest
                }
                if (classId == null) {
                    _ui.value = UiState(loading = false, error = dev.plattnericus.pokyh.core.i18n.I18n.s.tasks.noClassFound)
                    return@collectLatest
                }
                _ui.update { it.copy(currentUserId = s.stableUid ?: s.username, loading = it.reminder == null) }
                streamJob = launch { runFor(classId, token) }
            }
        }
    }

    private suspend fun runFor(classId: String, token: String) = coroutineScope {
        launch { runCatching { backendClient.me(token) }.onSuccess { user -> _ui.update { it.copy(isAdmin = user.isAdmin) } } }
        launch {
            loadReminder(classId, token)
            sseClient.sseReminders(classId, token)
                .catch { /* stream dropped for good — last loaded reminder stays on screen */ }
                .collect { list ->
                    list.find { it.id == reminderId }
                        ?.let { r -> _ui.update { it.copy(loading = false, error = null, reminder = r) } }
                }
        }
        launch {
            loadComments(classId, token)
            sseClient.sseReminderComments(reminderId, token)
                .catch { /* stream dropped for good — last loaded comments stay on screen */ }
                .collect { list -> _ui.update { it.copy(comments = list.map { c -> c.toCommentUiItem() }) } }
        }
    }

    private suspend fun loadReminder(classId: String, token: String) {
        runCatching { backendClient.reminders(classId, token) }
            .onSuccess { list ->
                val r = list.find { it.id == reminderId }
                _ui.update {
                    it.copy(loading = false, error = if (r == null) dev.plattnericus.pokyh.core.i18n.I18n.s.tasks.reminderNotFound else null, reminder = r ?: it.reminder)
                }
            }
            .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError) } }
    }

    private suspend fun loadComments(classId: String, token: String) {
        runCatching { backendClient.reminderComments(classId, reminderId, token) }
            .onSuccess { list -> _ui.update { it.copy(comments = list.map { c -> c.toCommentUiItem() }) } }
    }

    val pull = Pull(viewModelScope, appState) { read() }

    init {
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { read() } }
    }

    /** Retry button — the manual fallback for a dead SSE stream / failed initial load. */
    fun refresh() = pull.down()

    private suspend fun read() {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        loadReminder(classId, token)
        loadComments(classId, token)
    }

    fun addComment(body: String, parentId: String?, done: (CommentOutcome) -> Unit) {
        val s = appState.session.value
        val token = s?.apiToken
        val classId = s?.classId
        if (token == null || classId == null || body.isBlank()) return done(CommentOutcome.Failed)
        // Shown at once; taken back when the backend did not take it.
        val now = System.currentTimeMillis()
        val pending = CommentUiItem(
            id = PENDING_COMMENT_PREFIX + now,
            authorId = _ui.value.currentUserId,
            authorName = s?.username.orEmpty(),
            body = body,
            parentId = parentId,
            createdAtEpochMs = now,
        )
        _ui.update { it.copy(comments = it.comments + pending) }
        viewModelScope.launch {
            val posted = runCatching { backendClient.createReminderComment(classId, reminderId, body, parentId, token) }
            done(CommentOutcome.of(posted))
            val real = posted.getOrNull()?.toCommentUiItem()
            _ui.update { state ->
                val others = state.comments.filterNot { c -> c.id == pending.id }
                state.copy(comments = if (real == null || others.any { c -> c.id == real.id }) others else others + real)
            }
            if (posted.isSuccess) loadComments(classId, token)
        }
    }

    /** A heart for a comment, shown at once and put back when the backend did not take it. */
    fun likeComment(item: CommentUiItem, liked: Boolean) {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        fun show(value: CommentUiItem) = _ui.update { it.copy(comments = it.comments.map { c -> if (c.id == item.id) c.withMarksOf(value) else c }) }
        show(item.withHeart(liked))
        viewModelScope.launch {
            val ok = runCatching { backendClient.likeReminderComment(classId, reminderId, item.id, liked, token) }.isSuccess
            if (!ok) show(item)
        }
    }

    /** A broken heart for a comment, as the heart. */
    fun dislikeComment(item: CommentUiItem, disliked: Boolean) =
        mark(item, item.withBrokenHeart(disliked)) { classId, token -> backendClient.dislikeReminderComment(classId, reminderId, item.id, disliked, token) }

    /** An emoji for a comment, or none any more, as the heart. */
    fun reactToComment(item: CommentUiItem, emoji: String?) =
        mark(item, item.withEmoji(emoji)) { classId, token -> backendClient.reactToReminderComment(classId, reminderId, item.id, emoji, token) }

    private fun mark(item: CommentUiItem, after: CommentUiItem, send: suspend (classId: String, token: String) -> Unit) {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        fun show(value: CommentUiItem) = _ui.update { it.copy(comments = it.comments.map { c -> if (c.id == item.id) c.withMarksOf(value) else c }) }
        show(after)
        viewModelScope.launch {
            if (runCatching { send(classId, token) }.isFailure) show(item)
        }
    }

    val blockedPeople = appState.blockedPeople

    fun blockPerson(comment: CommentUiItem) = appState.blockPerson(comment.authorId, comment.authorName)

    /** Reports a comment, or the person who wrote it, to the moderators and says how it went. */
    suspend fun reportComment(comment: CommentUiItem, category: String, reason: String, person: Boolean): CommentOutcome {
        val s = appState.session.value
        val token = s?.apiToken ?: return CommentOutcome.Failed
        val classId = s.classId ?: return CommentOutcome.Failed
        return CommentOutcome.of(runCatching { backendClient.reportReminderComment(classId, reminderId, comment.id, category, reason, person, token) })
    }

    fun editComment(comment: CommentUiItem, body: String, done: (CommentOutcome) -> Unit) {
        val s = appState.session.value
        val token = s?.apiToken
        val classId = s?.classId
        if (token == null || classId == null) return done(CommentOutcome.Failed)
        viewModelScope.launch {
            val saved = runCatching { backendClient.updateReminderComment(classId, reminderId, comment.id, body, token) }
            done(CommentOutcome.of(saved))
            if (saved.isSuccess) loadComments(classId, token)
        }
    }

    val saving = kotlinx.coroutines.flow.MutableStateFlow(false)
    val saveError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    /** Saves a change (its creator, or an admin); the class sees it through the live stream. */
    fun editReminder(title: String, body: String, remindAt: String, onDone: () -> Unit) {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        saving.value = true
        saveError.value = null
        viewModelScope.launch {
            runCatching { backendClient.editReminder(classId, reminderId, title, body, remindAt, token) }
                .onSuccess { updated -> _ui.update { it.copy(reminder = updated) }; onDone() }
                .onFailure { saveError.value = it.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.tasks.saveFailed }
            saving.value = false
        }
    }

    /** Deletes the reminder (its creator, or an admin) and leaves the screen. */
    fun deleteReminder(onDone: () -> Unit) {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        viewModelScope.launch {
            runCatching { backendClient.deleteReminder(classId, reminderId, token) }
                .onSuccess { onDone() }
        }
    }

    fun deleteComment(comment: CommentUiItem) {
        val s = appState.session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        // Optimistic removal so the UI doesn't wait on the round-trip.
        val before = _ui.value.comments
        _ui.update { it.copy(comments = it.comments.filterNot { c -> c.id == comment.id }) }
        viewModelScope.launch {
            val deleted = runCatching { backendClient.deleteReminderComment(classId, reminderId, comment.id, token) }
            if (deleted.isFailure) _ui.update { it.copy(comments = before) }
            loadComments(classId, token)
        }
    }

    private fun ApiComment.toCommentUiItem(): CommentUiItem = CommentUiItem(
        id = id,
        authorId = stableUid,
        authorName = username,
        body = body,
        parentId = parentId,
        likes = likes,
        liked = liked,
        dislikes = dislikes,
        disliked = disliked,
        reactions = reactions,
        reaction = reaction,
        createdAtEpochMs = (parseRemindAt(createdAt) ?: java.time.Instant.EPOCH).toEpochMilli(),
        editedAtEpochMs = updatedAt?.takeIf { it != createdAt }?.let { parseRemindAt(it)?.toEpochMilli() },
    )
}
