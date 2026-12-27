package dev.plattnericus.pokyh.ui.register

import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.state.Pull
import kotlinx.coroutines.Job
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.NotebookDay
import dev.plattnericus.pokyh.data.model.NotebookFile
import dev.plattnericus.pokyh.data.model.NotebookItem
import dev.plattnericus.pokyh.data.model.RegisterDocumentEntry
import dev.plattnericus.pokyh.data.model.RegisterDocuments
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The Digitales Register's own places: its notebook (homework, tests, one's own reminders, what
 * can be ticked) and what the school hands out (the grades PDF, the report card, school
 * documents). Read and written through pokyh-backend's register routes.
 */
@HiltViewModel
class RegisterPlacesViewModel @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
) : ViewModel() {

    data class NotebookState(
        val future: Boolean = true,
        val days: Map<Boolean, List<NotebookDay>> = emptyMap(),
        val loading: Boolean = true,
        val error: String? = null,
        /** The entry being written ("type:id"), and the one whose write failed. */
        val busy: String? = null,
        val failed: String? = null,
        val adding: Boolean = false,
        val addError: String? = null,
    ) {
        val shown: List<NotebookDay>
            get() = days[future].orEmpty().filter { it.items.isNotEmpty() }
                .let { list -> if (future) list.sortedBy { it.date } else list.sortedByDescending { it.date } }
    }

    data class DocumentsState(
        val loading: Boolean = true,
        val error: String? = null,
        val documents: RegisterDocuments? = null,
        val certificate: String? = null,
        val opening: String? = null,
        val openFailed: String? = null,
    )

    private val _notebook = MutableStateFlow(NotebookState())
    val notebook: StateFlow<NotebookState> = _notebook.asStateFlow()

    private val _documents = MutableStateFlow(DocumentsState())
    val documents: StateFlow<DocumentsState> = _documents.asStateFlow()

    /** A file opened from either place, shown in the app's viewer. */
    private val _viewing = MutableStateFlow<UntisClient.DownloadedAttachment?>(null)
    val viewing: StateFlow<UntisClient.DownloadedAttachment?> = _viewing.asStateFlow()

    private val _link = MutableStateFlow<String?>(null)
    /** A link of the school documents to open (http and https only). */
    val link: StateFlow<String?> = _link.asStateFlow()

    private fun failure(e: Throwable): String {
        if (e is AppError && e.isSessionExpired) {
            appState.handleSessionExpired()
            return I18n.s.common.sessionExpired
        }
        return e.message ?: I18n.s.common.unknownError
    }

    // ── Notebook ────────────────────────────────────────────────────────────────

    /** Which of the two places is open: this belongs to one page. */
    private var openPlace: (() -> Job?)? = null
    val pull = Pull(viewModelScope, appState) { openPlace?.invoke()?.join() }

    init {
        // Signed in for real, or a server that gave no answer does again.
        viewModelScope.launch { appState.connected.collect { openPlace?.invoke() } }
    }

    fun loadNotebook(future: Boolean = _notebook.value.future): Job? {
        openPlace = { loadNotebook() }
        val session = appState.session.value ?: return null
        _notebook.update { it.copy(future = future, loading = it.days[future] == null, error = null) }
        return viewModelScope.launch {
            runCatching { untisClient.registerNotebook(session, future) }
                .onSuccess { days -> _notebook.update { it.copy(days = it.days + (future to days), loading = if (it.future == future) false else it.loading) } }
                .onFailure { e ->
                    val text = failure(e)
                    // The other half was picked meanwhile: its own answer counts.
                    _notebook.update { if (it.future == future) it.copy(loading = false, error = text) else it }
                }
        }
    }

    private fun key(item: NotebookItem) = "${item.type}:${item.id}"

    private fun change(item: NotebookItem, update: (NotebookItem) -> NotebookItem?) {
        _notebook.update { st ->
            st.copy(days = st.days.mapValues { (_, days) ->
                days.map { d -> d.copy(items = d.items.mapNotNull { if (key(it) == key(item)) update(it) else it }) }
            })
        }
    }

    fun toggle(item: NotebookItem) {
        val session = appState.session.value ?: return
        if (_notebook.value.busy != null) return
        val value = !item.checked
        _notebook.update { it.copy(busy = key(item), failed = null) }
        change(item) { it.copy(checked = value) }
        viewModelScope.launch {
            runCatching { untisClient.checkRegisterItem(session, item, value) }
                .onSuccess { _notebook.update { it.copy(busy = null) } }
                .onFailure { e ->
                    failure(e)
                    change(item) { it.copy(checked = !value) }
                    _notebook.update { it.copy(busy = null, failed = key(item)) }
                }
        }
    }

    fun remove(item: NotebookItem) {
        val session = appState.session.value ?: return
        if (_notebook.value.busy != null) return
        _notebook.update { it.copy(busy = key(item), failed = null) }
        viewModelScope.launch {
            runCatching { untisClient.deleteRegisterReminder(session, item.id) }
                .onSuccess { change(item) { null }; _notebook.update { it.copy(busy = null) }; Feedback.done { it.deleted } }
                .onFailure { e -> failure(e); _notebook.update { it.copy(busy = null, failed = key(item)) } }
        }
    }

    /** A reminder of one's own on [date] (YYYY-MM-DD); [onAdded] once it is saved, so a failure keeps the text. */
    fun add(date: String, text: String, onAdded: () -> Unit) {
        val session = appState.session.value ?: return
        if (text.isBlank()) {
            _notebook.update { it.copy(addError = I18n.s.register.errText) }
            return
        }
        _notebook.update { it.copy(adding = true, addError = null) }
        viewModelScope.launch {
            runCatching { untisClient.addRegisterReminder(session, date, text.trim()) }
                .onSuccess {
                    onAdded()
                    Feedback.done { it.saved }
                    val days = runCatching { untisClient.registerNotebook(session, true) }.getOrNull()
                    _notebook.update { st -> st.copy(adding = false, days = if (days != null) st.days + (true to days) else st.days) }
                }
                .onFailure { e -> failure(e); _notebook.update { it.copy(adding = false, addError = I18n.s.register.saveFailed) } }
        }
    }

    fun openTeacherFile(file: NotebookFile) = open("file:${file.parentId}:${file.id}") { untisClient.registerTeacherFile(it, file) }

    // ── Documents ───────────────────────────────────────────────────────────────

    fun loadDocuments(): Job? {
        openPlace = ::loadDocuments
        val session = appState.session.value ?: return null
        _documents.update { it.copy(loading = it.documents == null && it.certificate == null, error = null) }
        return viewModelScope.launch {
            // Each part on its own: a school without documents still shows the rest.
            val docs = async { runCatching { untisClient.registerDocuments(session) } }
            val card = async { runCatching { untisClient.registerCertificate(session) } }
            val d = docs.await()
            val c = card.await()
            val err = if (d.isFailure && c.isFailure) failure(d.exceptionOrNull()!!) else null
            _documents.update { it.copy(loading = false, error = err, documents = d.getOrElse { _ -> it.documents }, certificate = c.getOrElse { _ -> it.certificate }) }
        }
    }

    fun openReport() = open("report") { untisClient.registerGradesReport(it, I18n.s.register.reportTitle + ".pdf") }

    fun openDocument(entry: RegisterDocumentEntry) {
        val course = _documents.value.documents?.course ?: return
        if (entry.type == "link") {
            val session = appState.session.value ?: return
            _documents.update { it.copy(opening = "doc:${entry.id}", openFailed = null) }
            viewModelScope.launch {
                val url = runCatching { untisClient.registerDocumentLink(session, course, entry.id) }.getOrNull()
                _link.value = url
                _documents.update { it.copy(opening = null, openFailed = if (url == null) I18n.s.register.linkFailed else null) }
            }
            return
        }
        open("doc:${entry.id}") { untisClient.registerDocumentFile(it, course, entry) }
    }

    private fun open(key: String, load: suspend (dev.plattnericus.pokyh.data.model.UserSession) -> UntisClient.DownloadedAttachment?) {
        val session = appState.session.value ?: return
        if (_documents.value.opening != null) return
        _documents.update { it.copy(opening = key, openFailed = null) }
        viewModelScope.launch {
            val file = runCatching { load(session) }.onFailure { failure(it) }.getOrNull()
            _viewing.value = file
            _documents.update { it.copy(opening = null, openFailed = if (file == null) I18n.s.register.fileFailed else null) }
        }
    }

    /** The key of what is being opened right now (a file or a link), for the spinner. */
    val opening: String? get() = _documents.value.opening

    fun closeViewer() { _viewing.value = null }
    fun linkOpened() { _link.value = null }
}
