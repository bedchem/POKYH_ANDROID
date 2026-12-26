package dev.plattnericus.pokyh.ui.grades

import dev.plattnericus.pokyh.state.Pull
import kotlinx.coroutines.Job
import dev.plattnericus.pokyh.core.util.SchoolDates
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.GradeMath
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.storage.GradeDraftEntry
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/**
 * Fach-Detail mit Notenrechner + Zielnote-Rechner — port of `GradeSubjectView`'s state.
 *
 * iOS receives the already-loaded `subjects: [SubjectGrades]` array straight from `GradesView`'s
 * `@State`; Compose Navigation gives each destination its own ViewModel instance instead, so this
 * loads the current school year's grades itself (exactly what `GradesView` would have loaded for
 * the subject list it navigated from) and picks out [subjectId]'s entry.
 */
@HiltViewModel
class GradeSubjectViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
    private val prefsStore: PreferencesStore,
) : ViewModel() {

    val subjectId: Int = savedStateHandle.get<Int>("subjectId") ?: 0

    /** The school year the Noten screen was showing when this subject was opened. Without it
     * this screen always loaded the CURRENT year, so any subject reached from a past year came
     * back empty and the screen said "Fach nicht gefunden". */
    private val year: Int = savedStateHandle.get<Int>("year") ?: SchoolDates.currentSchoolYear

    private val _subject = MutableStateFlow<SubjectGrades?>(null)
    val subject: StateFlow<SubjectGrades?> = _subject.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** The register: what teachers noted in this subject (none for WebUntis). */
    private val _observations = MutableStateFlow<List<dev.plattnericus.pokyh.data.model.RegisterObservation>>(emptyList())
    val observations: StateFlow<List<dev.plattnericus.pokyh.data.model.RegisterObservation>> = _observations.asStateFlow()

    /** `GradeDraft` (GradeMath.swift) for this lesson — persisted via [PreferencesStore]. */
    private val _draft = MutableStateFlow(GradeDraftEntry())
    val draft: StateFlow<GradeDraftEntry> = _draft.asStateFlow()

    init {
        load()
        viewModelScope.launch { appState.connected.collect { load() } }
        _draft.value = SessionDrafts.map[subjectId] ?: GradeDraftEntry()
        // Drafts kept by older versions forever: dropped once.
        viewModelScope.launch { if (prefsStore.gradeDrafts.first().isNotEmpty()) prefsStore.setGradeDrafts(emptyMap()) }
    }

    val pull = Pull(viewModelScope, appState) { load()?.join() }

    fun retry() = pull.down()

    private fun load(): Job? {
        val session = appState.session.value ?: run { _loading.value = false; return null }
        return viewModelScope.launch {
            // Same key as the Noten tab: the stored year is there at once, also offline.
            val key = "grades-${session.studentId}-$year"
            val serializer = ListSerializer(SubjectGrades.serializer())
            if (_subject.value == null) _subject.value = offlineStore.peek(key, serializer)?.value?.firstOrNull { it.lessonId == subjectId }
            _loading.value = _subject.value == null
            _error.value = null
            try {
                val all = offlineStore.load(key, serializer) { untisClient.grades(session, session.studentId, year) }.value
                _subject.value = all.firstOrNull { it.lessonId == subjectId }
                // The register keeps the current school year only.
                if (session.isRegister && year == SchoolDates.currentSchoolYear) {
                    launch { _observations.value = runCatching { untisClient.registerObservations(session, subjectId) }.getOrDefault(emptyList()) }
                }
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _error.value = if (e.isSessionExpired) dev.plattnericus.pokyh.core.i18n.I18n.s.common.sessionExpired else e.message
            } catch (e: Exception) {
                _error.value = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
            } finally {
                _loading.value = false
            }
        }
    }

    /** `addCustom()` — validated via `GradeMath.parseGradeInput`. */
    fun addCustomGrade(rawInput: String) {
        val value = GradeMath.parseGradeInput(rawInput) ?: return
        persist(_draft.value.copy(customGrades = _draft.value.customGrades + value))
    }

    fun removeCustomGrade(index: Int) {
        val list = _draft.value.customGrades.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        persist(_draft.value.copy(customGrades = list))
    }

    /** Toggles a teacher grade between removed/restored (row's ✕ / ↩ action). */
    fun toggleTeacherGradeRemoved(gradeId: Long) {
        val ids = _draft.value.removedTeacherGradeIds
        val next = if (ids.contains(gradeId)) ids - gradeId else ids + gradeId
        persist(_draft.value.copy(removedTeacherGradeIds = next))
    }

    /** "Rechner zurücksetzen". */
    fun resetDraft() = persist(GradeDraftEntry())

    /** A quick-test grade (4–10) straight from its button. */
    fun addCustomValue(value: Double) = persist(_draft.value.copy(customGrades = _draft.value.customGrades + value))

    private fun persist(newDraft: GradeDraftEntry) {
        _draft.value = newDraft
        if (newDraft.isEmpty) SessionDrafts.map.remove(subjectId) else SessionDrafts.map[subjectId] = newDraft
    }
}

/** What-if drafts for the time the app runs (the web keeps them in session storage). */
private object SessionDrafts {
    val map = java.util.concurrent.ConcurrentHashMap<Int, GradeDraftEntry>()
}
