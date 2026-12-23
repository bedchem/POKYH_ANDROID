package dev.plattnericus.pokyh.ui.classreg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.ClassregEvent
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/** Port of `ClassregEventsView`'s `@State`/`load()` (ClassregEventsView.swift). */
@HiltViewModel
class ClassregViewModel @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
) : ViewModel() {

    /** Available school years for the picker menu, newest first — `SchoolDates.availableYears`. */
    val availableYears: List<Int> = SchoolDates.availableYears

    private val _year = MutableStateFlow(SchoolDates.currentSchoolYear)
    val year: StateFlow<Int> = _year.asStateFlow()

    private val _events = MutableStateFlow<List<ClassregEvent>>(emptyList())
    val events: StateFlow<List<ClassregEvent>> = _events.asStateFlow()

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

    init {
        load()
        viewModelScope.launch { appState.connected.collect { refresh() } }
    }

    /** Menu selection ("Button(\"\(y)/\(...)\") { year = y; Task { await load() } }"). */
    fun selectYear(y: Int) {
        if (y == _year.value) return
        _year.value = y
        load()
    }

    fun retry() = load()

    private fun load(): kotlinx.coroutines.Job? {
        val session = appState.session.value ?: return null
        return viewModelScope.launch {
            // An answer for a year no longer picked is dropped.
            val y = _year.value
            if (!_refreshing.value) _loading.value = true
            _error.value = null
            try {
                val list = offlineStore.load(
                    key = "classreg-${session.studentId}-$y",
                    serializer = ListSerializer(ClassregEvent.serializer()),
                ) { untisClient.classregEvents(session, session.studentId, y) }.value
                if (y == _year.value) _events.value = list
            } catch (e: AppError) {
                if (e.isSessionExpired) {
                    // Same handling as ClassregEventsView.swift's `app.handleSessionExpired()`.
                    appState.handleSessionExpired()
                    if (y == _year.value) _error.value = dev.plattnericus.pokyh.core.i18n.I18n.s.common.sessionExpired
                } else {
                    if (y == _year.value) _error.value = e.message
                }
            } catch (e: Exception) {
                if (y == _year.value) _error.value = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
            } finally {
                if (y == _year.value) _loading.value = false
            }
        }
    }
}
