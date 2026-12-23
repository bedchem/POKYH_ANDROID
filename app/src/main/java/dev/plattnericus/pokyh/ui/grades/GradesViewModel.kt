package dev.plattnericus.pokyh.ui.grades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.untis.SchoolYears
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.data.untis.updateGradeScale
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/** Port of `GradesView`'s state/loading (SwiftUI `@State` + `.task(id: year)`). */
@HiltViewModel
class GradesViewModel @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val widgetDataBridge: WidgetDataBridge,
    private val offlineStore: OfflineStore,
    private val schoolYears: SchoolYears,
    private val preferencesStore: PreferencesStore,
    private val notifications: dev.plattnericus.pokyh.core.notifications.PokyhNotifications,
) : ViewModel() {

    /** Labelled in the language in use by the screen (`sortLabel`). */
    enum class SortMode { NAME, AVG_DESC, AVG_ASC, RECENT }

    private val _year = MutableStateFlow(SchoolDates.currentSchoolYear)
    val year: StateFlow<Int> = _year.asStateFlow()

    /** The school years to pick, newest first ([SchoolYears]). */
    val availableYears: StateFlow<List<Int>> = schoolYears.years(_year).stateIn(viewModelScope, SharingStarted.Eagerly, schoolYears.first(_year.value))

    private val _sort = MutableStateFlow(SortMode.NAME)
    val sort: StateFlow<SortMode> = _sort.asStateFlow()

    private val _subjects = MutableStateFlow<List<SubjectGrades>>(emptyList())
    val subjects: StateFlow<List<SubjectGrades>> = _subjects.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                load()?.join()
            } finally {
                _refreshing.value = false
            }
        }
    }

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** When the grades on screen were produced, and whether they came off the disk. */
    private val _freshness = MutableStateFlow(Freshness())
    val freshness: StateFlow<Freshness> = _freshness.asStateFlow()

    data class Freshness(val savedAt: Long = 0L, val stale: Boolean = false)

    /** The tab is on screen: the new-grade notifications in the shade go. */
    fun onShown() {
        appState.session.value?.let { notifications.dismissGrades(it.username) }
    }

    init {
        // The order picked last time stays picked.
        viewModelScope.launch {
            val stored = preferencesStore.gradesSort.firstOrNull()
            SortMode.entries.firstOrNull { it.name == stored }?.let { _sort.value = it }
        }
        load()
        viewModelScope.launch { schoolYears.load() }
        viewModelScope.launch { appState.connected.collect { load(); schoolYears.load() } }
    }

    /** Menu selection ("Button(\"\(y)/...\") { year = y; Task { await load() } }"). */
    fun selectYear(y: Int) {
        if (y == _year.value) return
        _year.value = y
        load()
    }

    fun selectSort(mode: SortMode) {
        _sort.value = mode
        viewModelScope.launch { preferencesStore.setGradesSort(mode.name) }
    }

    fun retry() = load()

    private fun load(): kotlinx.coroutines.Job? {
        val session = appState.session.value ?: return null
        // An answer for a year no longer picked is dropped.
        val y = _year.value
        return viewModelScope.launch {
            _error.value = null
            val key = "grades-${session.studentId}-$y"
            val stored = runCatching { offlineStore.peek(key, ListSerializer(SubjectGrades.serializer())) }.getOrNull()
            if (y != _year.value) return@launch
            if (stored != null && stored.value.isNotEmpty()) {
                _subjects.value = stored.value
                _freshness.value = Freshness(stored.savedAt, false)
                _loading.value = false
            } else {
                _loading.value = true
            }
            try {
                // `year == currentSchoolYear ? nil : year` — the client resolves `null` to the
                // WebUntis "current" schoolyear itself, exactly like the iOS call site.
                val requestedYear = if (y == SchoolDates.currentSchoolYear) null else y
                val result = offlineStore.load(
                    key = key,
                    serializer = ListSerializer(SubjectGrades.serializer()),
                ) { untisClient.grades(session, session.studentId, requestedYear) }
                if (y != _year.value) return@launch
                dev.plattnericus.pokyh.core.util.GradeEntryOrder.observe(result.value)
                // The school's grading scale, from these marks (core/util/GradeScale.kt).
                untisClient.updateGradeScale(session, result.value, y, requestedYear == null, offlineStore)
                if (y != _year.value) return@launch
                _subjects.value = result.value
                _freshness.value = Freshness(result.savedAt, result.stale)
                // A restored copy must not overwrite the widget: its snapshot may well be newer
                // than the one this screen just read off the disk.
                if (!result.stale) widgetDataBridge.publishGrades(result.value, session.username)
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                if (y == _year.value) _error.value = if (e.isSessionExpired) dev.plattnericus.pokyh.core.i18n.I18n.s.common.sessionExpired else e.message
            } catch (e: Exception) {
                if (y == _year.value) _error.value = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
            } finally {
                if (y == _year.value) _loading.value = false
            }
        }
    }
}
