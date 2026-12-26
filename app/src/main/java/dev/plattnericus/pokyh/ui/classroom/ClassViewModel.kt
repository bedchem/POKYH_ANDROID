package dev.plattnericus.pokyh.ui.classroom

import kotlinx.serialization.KSerializer
import dev.plattnericus.pokyh.data.storage.CachedValue
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.state.Pull
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.first
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.toYyyyMMdd
import dev.plattnericus.pokyh.core.util.todayLocalDate
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.ApiClass
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.ClassService
import dev.plattnericus.pokyh.data.model.ClassregEvent
import dev.plattnericus.pokyh.data.model.HomeworkItem
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.serialization.builtins.ListSerializer

/**
 * Klasse. Two independent halves, deliberately kept separate so one failing doesn't blank the
 * other:
 *
 *  - the POKYH backend's class record ([klass]) — name, join code, member list;
 *  - a WebUntis **overview** ([overview]) mirroring the web frontend's class page — recent
 *    class-register entries, still-open absences, and this/next week's exams.
 *
 * The overview's three WebUntis calls run concurrently and each swallow their own failure: a
 * locked `classregevents` permission shouldn't cost you the exam list.
 */
@dagger.hilt.android.lifecycle.HiltViewModel
class ClassViewModel @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
) : ViewModel() {

    /** `var hasBackend: Bool { app.session?.apiToken != nil }`. */
    val hasBackend: Boolean get() = appState.session.value?.apiToken != null
    val backendStatus = appState.backendStatus

    private val _klass = MutableStateFlow<ApiClass?>(null)
    val klass: StateFlow<ApiClass?> = _klass.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _overview = MutableStateFlow(if (appState.session.value?.hasUntis == true) ClassOverview.Unread else ClassOverview())
    val overview: StateFlow<ClassOverview> = _overview.asStateFlow()

    private var overviewRead = false

    val klasseName: String get() = appState.session.value?.klasseName.orEmpty()
    /** The Digitales Register keeps no class register entries and no class duties. */
    val isRegister: Boolean get() = appState.session.value?.isRegister == true
    val schoolYear: Int get() = SchoolDates.currentSchoolYear

    init {
        if (hasBackend) load() else loadStoredClass()
        loadOverview()
        viewModelScope.launch { appState.connected.collect { retry() } }
    }

    fun retry() {
        load()
        loadOverview()
    }

    val pull = Pull(viewModelScope, appState) { listOfNotNull(load(), loadOverview()).joinAll() }

    private fun classKey(username: String) = "class-${username.lowercase()}"

    /** The stored copy of the account, no token: the class list as it was last loaded on this device. */
    private fun loadStoredClass() {
        val session = appState.session.value ?: return
        if (!appState.onStoredCopy) return
        viewModelScope.launch {
            _klass.value = offlineStore.peek(classKey(session.username), ApiClass.serializer())?.value
            // Nothing kept and the sign-in still on its way: the page goes on loading.
            if (_klass.value == null) appState.catchingUp.first { !it }
            if (!hasBackend) _loading.value = false
        }
    }

    private fun load(): Job? {
        val session = appState.session.value ?: return null
        val token = session.apiToken ?: return null
        return viewModelScope.launch {
            if (_klass.value == null) _klass.value = offlineStore.peek(classKey(session.username), ApiClass.serializer())?.value
            _loading.value = _klass.value == null
            _error.value = null
            try {
                // myClass answers null for both "no class" and a failed request, so only a real
                // class is stored — a dropped connection must not erase the offline copy.
                val fresh = backendClient.myClass(token)
                if (fresh != null) offlineStore.save(classKey(session.username), fresh, ApiClass.serializer())
                _klass.value = fresh
            } catch (e: AppError) {
                _error.value = e.message
            } catch (e: Exception) {
                _error.value = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
            } finally {
                _loading.value = false
            }
        }
    }

    /**
     * The WebUntis half. Runs whether or not the POKYH backend is reachable — these come from
     * WebUntis, so they're available even for an account with no POKYH class.
     */
    private fun loadOverview(): Job? {
        val session = appState.session.value ?: return null
        if (!session.hasUntis) return null

        return viewModelScope.launch {
            // What this phone kept, at once; what is there stays while it is read again.
            if (!overviewRead) {
                val stored = overview(session, stored = true)
                // Only the parts nothing is known of wait for the answer.
                _overview.value = stored.copy(loading = !stored.complete)
            }
            _overview.value = overview(session, stored = false)
            overviewRead = true
        }
    }

    /** Every part of the page, [stored] on this phone or read anew. */
    private suspend fun overview(session: UserSession, stored: Boolean): ClassOverview {
        val studentId = session.studentId
        suspend fun <T> read(key: String, serializer: KSerializer<T>, fetch: suspend () -> T): CachedValue<T>? =
            runCatching { if (stored) offlineStore.peek(key, serializer) else offlineStore.load(key, serializer, fetch) }.getOrNull()
        val today = todayLocalDate()
        // The school week: from Saturday 17:00 the coming one, as on the web.
        val thisMonday = dev.plattnericus.pokyh.core.util.schoolWeekMonday()
        val nextMonday = thisMonday.plus(7, DateTimeUnit.DAY)
        val weekAfter = thisMonday.plus(14, DateTimeUnit.DAY)
        // "Letzte 3 Monate", as a YYYYMMDD threshold.
        val threeMonthsAgo = today.plus(-3, DateTimeUnit.MONTH).toYyyyMMdd()

        // Each source uses the same disk key as its own screen, so offline this shows whatever
        // was last loaded there — and a null result means "unknown", never "nothing".
        return coroutineScope {
            val eventsJob = async {
                read("classreg-$studentId-$schoolYear", ListSerializer(ClassregEvent.serializer())) {
                    untisClient.classregEvents(session, studentId, schoolYear)
                }?.value
            }
            val absencesJob = async {
                read("absences-$studentId-$schoolYear", ListSerializer(AbsenceEntry.serializer())) {
                    untisClient.absences(session, studentId, SchoolDates.yearStart(schoolYear).toString(), SchoolDates.yearEnd(schoolYear).toString())
                }?.value
            }
            fun weekJob(monday: kotlinx.datetime.LocalDate) = async {
                read("tt-$studentId-$monday", ListSerializer(TimetableEntry.serializer())) {
                    untisClient.timetable(session, studentId, monday.toString())
                }
                    // An old empty week may have got its lessons since; one of today is a week without any (holidays).
                    ?.takeUnless { it.stale && it.value.isEmpty() && System.currentTimeMillis() - it.savedAt > DAY_MS }?.value
            }
            val thisWeekJob = weekJob(thisMonday)
            val nextWeekJob = weekJob(nextMonday)
            val servicesJob = async {
                read("classservices-$studentId-$schoolYear", ListSerializer(ClassService.serializer())) { untisClient.classServices(session) }?.value
            }
            // Homework due in this and next week, one request for both.
            val homeworkJob = async {
                read("homework-$studentId-$thisMonday", ListSerializer(HomeworkItem.serializer())) {
                    untisClient.homeworks(session, thisMonday.toYyyyMMdd(), weekAfter.plus(-1, DateTimeUnit.DAY).toYyyyMMdd())
                }?.value
            }

            val eventsResult = eventsJob.await()
            val events = eventsResult.orEmpty()
                .filter { it.createDate >= threeMonthsAgo }
                .sortedByDescending { it.createDate }
                .take(5)

            val absencesResult = absencesJob.await()
            val openAbsences = absencesResult.orEmpty()
                .filter { !it.isExcused }
                .sortedByDescending { it.startDate }
            val thisWeek = thisWeekJob.await()
            val nextWeek = nextWeekJob.await()

            fun examsIn(entries: List<TimetableEntry>, fromInclusive: Int, toExclusive: Int) = entries
                .filter { it.isExam && it.date >= fromInclusive && it.date < toExclusive }
                .distinctBy { it.date to it.startTime to it.subjectName }
                .sortedWith(compareBy({ it.date }, { it.startTime }))

            val services = servicesJob.await()
            val homework = homeworkJob.await()
            // Open homework only, soonest first (as on the web).
            val openHomework = homework.orEmpty().filter { !it.completed && it.dueDate > 0 }.sortedBy { it.dueDate }
            fun homeworkIn(fromInclusive: Int, toExclusive: Int) =
                openHomework.filter { it.dueDate >= fromInclusive && it.dueDate < toExclusive }

            ClassOverview(
                loading = false,
                recentEvents = events,
                openAbsences = openAbsences,
                examsThisWeek = examsIn(thisWeek.orEmpty(), thisMonday.toYyyyMMdd(), nextMonday.toYyyyMMdd()),
                examsNextWeek = examsIn(nextWeek.orEmpty(), nextMonday.toYyyyMMdd(), weekAfter.toYyyyMMdd()),
                classServices = services.orEmpty(),
                homeworkThisWeek = homeworkIn(thisMonday.toYyyyMMdd(), nextMonday.toYyyyMMdd()),
                homeworkNextWeek = homeworkIn(nextMonday.toYyyyMMdd(), weekAfter.toYyyyMMdd()),
                eventsUnknown = eventsResult == null,
                absencesUnknown = absencesResult == null,
                thisWeekUnknown = thisWeek == null,
                nextWeekUnknown = nextWeek == null,
                servicesUnknown = services == null,
                homeworkUnknown = homework == null,
            )
        }
    }
}

private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * The WebUntis-sourced part of the Klasse screen, the same parts as the web frontend's class
 * page: class-register entries, open absences, Klassendienste (`classreg/classservices`), and the
 * exams and open homework (`homeworks/lessons`) of this and next week.
 */
data class ClassOverview(
    val loading: Boolean = false,
    val recentEvents: List<ClassregEvent> = emptyList(),
    val openAbsences: List<AbsenceEntry> = emptyList(),
    val examsThisWeek: List<TimetableEntry> = emptyList(),
    val examsNextWeek: List<TimetableEntry> = emptyList(),
    val classServices: List<ClassService> = emptyList(),
    val homeworkThisWeek: List<HomeworkItem> = emptyList(),
    val homeworkNextWeek: List<HomeworkItem> = emptyList(),
    /** The source could not be loaded and nothing is stored — an empty list here is unknown. */
    val eventsUnknown: Boolean = false,
    val absencesUnknown: Boolean = false,
    val thisWeekUnknown: Boolean = false,
    val nextWeekUnknown: Boolean = false,
    val servicesUnknown: Boolean = false,
    val homeworkUnknown: Boolean = false,
) {
    /** Every source is known. */
    val complete: Boolean get() = !(eventsUnknown || absencesUnknown || thisWeekUnknown || nextWeekUnknown || servicesUnknown || homeworkUnknown)

    companion object {
        /** Nothing looked up yet, not even on this phone. */
        val Unread = ClassOverview(
            loading = true, eventsUnknown = true, absencesUnknown = true, thisWeekUnknown = true, nextWeekUnknown = true, servicesUnknown = true, homeworkUnknown = true,
        )
    }
}
