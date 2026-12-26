package dev.plattnericus.pokyh.ui.classreg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.ClassregEvent
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.SchoolYears
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

/** Port of `ClassregEventsView`'s `@State`/`load()` (ClassregEventsView.swift). */
@HiltViewModel
class ClassregViewModel @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
    private val schoolYears: SchoolYears,
) : ViewModel() {

    private val _year = MutableStateFlow(SchoolDates.currentSchoolYear)
    val year: StateFlow<Int> = _year.asStateFlow()

    /** The school years to pick, newest first ([SchoolYears]). */
    val availableYears: StateFlow<List<Int>> = schoolYears.years(_year).stateIn(viewModelScope, SharingStarted.Eagerly, schoolYears.first(_year.value))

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
                appState.reconnect()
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
        viewModelScope.launch { schoolYears.load() }
        viewModelScope.launch { appState.connected.collect { load(); schoolYears.load() } }
    }

    /** Menu selection ("Button(\"\(y)/\(...)\") { year = y; Task { await load() } }"). */
    fun selectYear(y: Int) {
        if (y == _year.value) return
        _year.value = y
        _events.value = emptyList()
        load()
    }

    fun retry() = load()

    private fun load(): kotlinx.coroutines.Job? {
        val session = appState.session.value ?: return null
        return viewModelScope.launch {
            // An answer for a year no longer picked is dropped.
            val y = _year.value
            if (!_refreshing.value) _loading.value = _events.value.isEmpty()
            _error.value = null
            val key = "classreg-${session.studentId}-$y"
            val serializer = ListSerializer(ClassregEvent.serializer())
            // The stored entries at once; the fresh ones replace them.
            if (_events.value.isEmpty()) {
                val stored = offlineStore.peek(key, serializer)?.value
                if (y == _year.value && !stored.isNullOrEmpty()) {
                    _events.value = stored
                    _loading.value = false
                }
            }
            try {
                val list = offlineStore.load(key, serializer) { untisClient.classregEvents(session, session.studentId, y) }.value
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
