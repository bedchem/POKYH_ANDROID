package dev.plattnericus.pokyh.ui.home

import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import dev.plattnericus.pokyh.ui.absences.mayReportAbsence
import kotlinx.coroutines.withContext
import dev.plattnericus.pokyh.core.calm.calmly
import dev.plattnericus.pokyh.core.calm.Calm
import dev.plattnericus.pokyh.core.calm.Work
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.images.ImagePrefetcher
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.GradeMath
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.mondayOfWeek
import dev.plattnericus.pokyh.core.util.todayLocalDate
import dev.plattnericus.pokyh.core.util.weighted
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.DishRatingsLive
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.GradeEntry
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.sync.Outbox
import dev.plattnericus.pokyh.data.sync.OutboxItem
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.data.untis.updateGradeScale
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.navigation.AppTab
import dev.plattnericus.pokyh.ui.reminders.visibleReminders
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.serialization.builtins.ListSerializer
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AbsenceEntry

/**
 * HomeView.swift, ported. No repository layer — timetable/grades/exams load only with a linked
 * WebUntis account ([UserSession.hasUntis]); the mensa menu always loads from the POKYH backend.
 * Mirrors the Swift `loadAll()`'s `async let` fan-out via [coroutineScope] + [async].
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val backendClient: BackendClient,
    private val preferencesStore: PreferencesStore,
    private val offlineStore: OfflineStore,
    private val imagePrefetcher: ImagePrefetcher,
    private val outbox: Outbox,
    private val dishRatingsLive: DishRatingsLive,
    private val parentDaysStore: ParentDaysStore,
) : ViewModel() {

    /** The parent-teacher days coming up, for the notice under the greeting. */
    val parentDays: StateFlow<ParentDaysStore.State> = parentDaysStore.state

    /** A grade for "Letzte Noten": the web's `RecentGrade` (components/dashboard/widgets.tsx). */
    data class RecentGrade(
        val id: Long,
        val subject: String,
        val value: Double,
        val date: Int,
        val examType: String = "",
        val lessonId: Int = 0,
    )

    data class UiState(
        val session: UserSession? = null,
        val loadingGrades: Boolean = true,
        val recentGrades: List<RecentGrade> = emptyList(),
        /** The grades could not be loaded at all — "noch keine Noten" would be a guess. */
        val gradesUnavailable: Boolean = false,
        /** At least one of the sampled weeks could not be loaded, so "no exams" is unknown. */
        val examsUnknown: Boolean = false,
        val loadingMensa: Boolean = true,
        val mensaWeek: List<MensaWeekDay> = emptyList(),
        /** The menu shown is this week's (otherwise next week's). */
        val mensaThisWeek: Boolean = true,
        /** When the menu was produced, and whether it came off the disk. */
        val mensaSavedAt: Long = 0L,
        val mensaStale: Boolean = false,
        val dishRatings: Map<String, DishRatingsData> = emptyMap(),
        /**
         * True until the batch of star ratings for this week's dishes has resolved one way or
         * the other.
         *
         * An explicit flag rather than `dishRatings.isEmpty()`, which cannot tell "not fetched
         * yet" from "fetched, and nothing is rated" — and would leave the placeholder
         * shimmering forever in the second case.
         */
        val loadingDishRatings: Boolean = true,
        /** Ratings could not be fetched — a dish without one is unknown, not unrated. */
        val dishRatingsUnavailable: Boolean = false,
        val gradeAverage: Double? = null,
        val subjectCount: Int = 0,
        /** The inbox's newest messages, for "Nachrichten". */
        val recentMessages: List<dev.plattnericus.pokyh.data.model.MessagePreview> = emptyList(),
        val loadingMessages: Boolean = true,
        val messagesUnavailable: Boolean = false,
        /** WebUntis lets this account report absences: Home offers "Abwesenheit melden". */
        val canReport: Boolean = false,
        /** The absences tile's small print: the rate and the hours missed (see loadAbsenceNote). */
        val absenceNote: String? = null,
        val openTodos: List<ApiTodo> = emptyList(),
        val todosLoaded: Boolean = false,
        /** Nothing loaded and nothing stored — the widget says so instead of "keine Todos". */
        val todosUnavailable: Boolean = false,
        val upcomingReminders: List<ApiReminder> = emptyList(),
        val remindersLoaded: Boolean = false,
        val remindersUnavailable: Boolean = false,
        /** Created offline, waiting in the outbox. */
        val pendingTodos: Int = 0,
        val pendingReminders: Int = 0,
        val examsLoaded: Boolean = false,
        val nextExam: TimetableEntry? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(UiState(session = appState.session.value))

    /** Every exam from the sampled weeks; [nextUpcomingExam] picks against the clock. */
    @Volatile private var examCandidates: List<TimetableEntry> = emptyList()

    // Ten answers arrive in the first second: the page is drawn anew for all of them together.
    /** The day it is, also after midnight in an app that stayed open. */
    val day = appState.day
    val uiState: StateFlow<UiState> = _state.calmly().stateIn(viewModelScope, SharingStarted.Eagerly, _state.value)

    init {
        viewModelScope.launch { appState.session.collect { s -> _state.update { it.copy(session = s) } } }
        viewModelScope.launch { loadAll() }
        viewModelScope.launch {
            appState.blockedPeople.collect {
                blocked = it
                if (_state.value.remindersLoaded) showReminders(readReminders)
            }
        }
        // "Nächste Schularbeit" moves on by itself once the shown exam has ended, without a reload.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30_000)
                val next = nextUpcomingExam(examCandidates)
                if (next != _state.value.nextExam) _state.update { it.copy(nextExam = next) }
            }
        }
        // Silently re-check on every background→foreground return (AppState.resumeSignal) — a
        // WebUntis session that expired while backgrounded surfaces via loadThisWeek's
        // AppError.isSessionExpired catch instead of leaving stale data on screen.
        viewModelScope.launch {
            var seen = appState.resumeSignal.value
            appState.resumeSignal.collect { signal ->
                if (signal != seen) {
                    seen = signal
                    loadAll()
                }
            }
        }
        // A vote cast on a dish page (or taken back) shows on the Home menu strip right away.
        viewModelScope.launch {
            backendClient.ratingUpdates.collect { updates ->
                if (updates.isNotEmpty()) _state.update { it.copy(dishRatings = it.dishRatings + updates) }
            }
        }
        // Votes from anyone else — browser or another phone — arrive through the same map.
        viewModelScope.launch { dishRatingsLive.updates.collect { } }
        // So do comments: how many each dish has.
        viewModelScope.launch {
            dishRatingsLive.commentCounts.collect { counts ->
                _state.update { s -> s.copy(mensaWeek = s.mensaWeek.map { day -> day.copy(dishes = day.dishes.map { counts.on(it) }) }) }
            }
        }
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { loadAll(force = true) } }
        // An offline session that just got its token back: the POKYH widgets can load for real.
        viewModelScope.launch {
            appState.session.map { it?.apiToken != null }.distinctUntilChanged().collect { hasToken ->
                if (hasToken) {
                    launch { loadBackendWidgets() }
                    loadDishRatings(_state.value.mensaWeek.flatMap { day -> day.dishes }.map { dish -> dish.id })
                }
            }
        }
        // An offline session (no WebUntis token: the unlock lost the race to WebUntis) that the
        // background sign-in just upgraded: everything from WebUntis — grades, exams, the
        // absence note and whether "Abwesenheit melden" shows — loads for real now. Before, it
        // stayed on the offline result until the app was restarted.
        viewModelScope.launch {
            appState.session
                // The Digitales Register has no WebUntis token: there the POKYH one counts.
                .map { it?.username to (if (it?.isRegister == true) it.apiToken != null else it?.bearerToken?.isNotEmpty()) }
                .distinctUntilChanged()
                .drop(1)
                .collect { (_, hasToken) -> if (hasToken == true) loadAll() }
        }
        // Queued Todos/Erinnerungen: count them, and reload once one has gone out.
        viewModelScope.launch {
            outbox.pending.collect { items ->
                val user = appState.session.value?.username?.trim()?.lowercase()
                val mine = items.filter { it.username == user }
                val todos = mine.count { it.kind == OutboxItem.Kind.Todo }
                val reminders = mine.count { it.kind == OutboxItem.Kind.Reminder }
                val sent = todos < _state.value.pendingTodos || reminders < _state.value.pendingReminders
                _state.update { it.copy(pendingTodos = todos, pendingReminders = reminders) }
                if (sent) loadBackendWidgets()
            }
        }
    }

    /**
     * "Offene Todos" and "Anstehende Erinnerungen" — from the server when there is a token,
     * otherwise from the copy the Todos/Erinnerungen screens stored (same disk keys).
     */
    private suspend fun loadBackendWidgets() = withContext(Work.reading) { readBackendWidgets() }

    private suspend fun readBackendWidgets() {
        val stored = appState.session.value ?: return
        val user = stored.username.lowercase()
        val todoKey = "todos-$user"
        val reminderKey = "reminders-$user"
        val todoSerializer = ListSerializer(ApiTodo.serializer())
        val reminderSerializer = ListSerializer(ApiReminder.serializer())

        // What this phone kept, at once.
        offlineStore.peek(todoKey, todoSerializer)?.let { showTodos(it.value) }
        offlineStore.peek(reminderKey, reminderSerializer)?.let { showReminders(it.value) }
        // The sign-in is still on its way: its token starts this again (see above).
        if (stored.apiToken == null && appState.catchingUp.value && appState.awaitApiToken() != null) return

        val session = appState.session.value ?: return
        val token = session.apiToken
        val classId = session.classId
        coroutineScope {
            launch {
                showTodos(
                    if (token == null) offlineStore.peek(todoKey, todoSerializer)?.value
                    else runCatching { offlineStore.load(todoKey, todoSerializer) { backendClient.todos(session.username, token) }.value }.getOrNull(),
                )
            }
            launch {
                showReminders(
                    if (token == null || classId == null) offlineStore.peek(reminderKey, reminderSerializer)?.value
                    else runCatching { offlineStore.load(reminderKey, reminderSerializer) { backendClient.reminders(classId, token) }.value }.getOrNull(),
                )
            }
        }
    }

    private fun showTodos(todos: List<ApiTodo>?) = _state.update {
        it.copy(openTodos = todos.orEmpty().filter { t -> !t.done }, todosLoaded = true, todosUnavailable = todos == null)
    }

    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var readReminders: List<ApiReminder>? = null

    /** Only what is still to come, as on the web's tile, and nothing of blocked people. */
    private fun showReminders(reminders: List<ApiReminder>?) {
        readReminders = reminders
        val now = java.time.Instant.now()
        val ahead = visibleReminders(reminders.orEmpty(), blocked)
            .filter { r -> dev.plattnericus.pokyh.ui.reminders.parseRemindAt(r.remindAt)?.let { !it.isBefore(now) } ?: true }
        _state.update { it.copy(upcomingReminders = ahead, remindersLoaded = true, remindersUnavailable = reminders == null) }
    }

    /** Bound to [dev.plattnericus.pokyh.ui.components.ErrorStateView]'s retry action. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                appState.reconnect()
                loadAll(force = true)
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun retry() {
        viewModelScope.launch { loadAll() }
    }

    /** Shortcuts card "Noten" — switches the bottom tab instead of pushing a route (SchoolHubViewModel does the same). */
    fun selectGradesTab() = appState.selectTab(AppTab.Grades)

    /** Mensa block tap — switches to the Mensa tab instead of pushing a route. */
    fun selectMensaTab() = appState.selectTab(AppTab.Mensa)

    /** The school has no menu in the app, and the account can say where its canteen's is. */
    val mensaMissing: StateFlow<Boolean> = combine(backendClient.mensaAvailable, appState.session) { available, s -> available == false && s?.apiToken != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private suspend fun loadAll(force: Boolean = false) = withContext(Work.reading) { readAll(force) }

    private suspend fun readAll(force: Boolean) {
        _state.update { it.copy(error = null) }
        val session = appState.session.value
        try {
            coroutineScope {
                // Mensa kommt aus dem Backend -> immer; Stundenplan/Noten/Prüfungen nur mit
                // verknüpftem WebUntis-Konto.
                val mensaJob = async { loadMensa(force) }
                val backendJob = async { loadBackendWidgets() }
                if (session?.hasUntis == true) {
                    val weekJob = async { loadThisWeek(session) }
                    // The Stundenplan's school week and the one after, stored ahead so the tab
                    // opens on a drawn week instead of a spinner.
                    launch { preloadTimetable(session) }
                    val gradesJob = async { loadGrades(session) }
                    val examsJob = async { loadExams(session) }
                    val absencesJob = async { loadAbsenceNote(session) }
                    val messagesJob = async { loadMessages(session) }
                    launch { parentDaysStore.load(force) }
                    launch { offlineStore.mayReportAbsence(session, untisClient) { may -> _state.update { it.copy(canReport = may) } } }
                    weekJob.await()
                    gradesJob.await()
                    examsJob.await()
                    absencesJob.await()
                    messagesJob.await()
                } else {
                    _state.update { it.copy(loadingGrades = false, examsLoaded = true, loadingMessages = false) }
                }
                mensaJob.await()
                backendJob.await()
            }
        } catch (e: Exception) {
            _state.update { it.copy(error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError) }
        }
    }

    /**
     * The absences tile's small print, as on the web: the rate and the hours missed when
     * Abwesenheiten has worked them out for this year's absences ([AbsenceCalc]), the hours alone
     * otherwise. Shown from the stored copy first.
     */
    /** The inbox, as Nachrichten keeps it (same key), the stored copy first. */
    private suspend fun loadMessages(session: UserSession) {
        val key = "messages-${session.username.lowercase()}-${dev.plattnericus.pokyh.data.model.MessageFolder.Inbox.rawValue}"
        val serializer = ListSerializer(dev.plattnericus.pokyh.data.model.MessagePreview.serializer())
        runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.let { c -> _state.update { it.copy(recentMessages = c.value, loadingMessages = false) } }
        val fresh = runCatching {
            offlineStore.load(key, serializer) { untisClient.messages(session, dev.plattnericus.pokyh.data.model.MessageFolder.Inbox) }.value
        }.getOrNull()
        _state.update {
            if (fresh != null) it.copy(recentMessages = fresh, loadingMessages = false, messagesUnavailable = false)
            else it.copy(loadingMessages = false, messagesUnavailable = it.recentMessages.isEmpty())
        }
    }

    /** The exam's day in the Stundenplan. */
    fun openTimetableAt(dateNum: Int, lessonId: Int? = null) = appState.openTimetableAt(dateNum, lessonId)

    /** What Abwesenheiten reads anew is said here too. */
    private var absenceNews: Job? = null

    private suspend fun loadAbsenceNote(session: UserSession) {
        val year = SchoolDates.currentSchoolYear
        val key = "absences-${session.studentId}-$year"
        val serializer = ListSerializer(AbsenceEntry.serializer())
        val calc = dev.plattnericus.pokyh.ui.absences.AbsenceCalc
        // The school's own minutes, as Abwesenheiten keeps them too: both say the same number.
        val minutesKey = "abstimes-${session.studentId}-$year"
        val minutesSerializer = ListSerializer(dev.plattnericus.pokyh.ui.absences.AbsenceCalc.OfficialMinute.serializer())
        suspend fun note() {
            val list = runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.value ?: return
            val official = runCatching { offlineStore.peek(minutesKey, minutesSerializer) }.getOrNull()?.value
            val text = calc.note(context, session.studentId, year, list, official)
            _state.update { it.copy(absenceNote = text) }
        }
        note()
        val from = SchoolDates.yearStart(year).toString()
        val to = SchoolDates.yearEnd(year).toString()
        coroutineScope {
            val minutes = async { runCatching { offlineStore.load(minutesKey, minutesSerializer) { untisClient.absenceTimes(session, session.studentId, from, to) } } }
            val absences = runCatching { offlineStore.load(key, serializer) { untisClient.absences(session, session.studentId, from, to) } }.getOrNull()?.value
            minutes.await()
            absences
        }?.let { list ->
            note()
            absenceNews?.cancel()
            absenceNews = viewModelScope.launch(Work.reading) { offlineStore.changed.filter { it == key || it == minutesKey }.conflate().collect { note() } }
            // Preload the year's lessons (the rate's whole, up to June) in the background, so
            // Abwesenheiten — "Bisher" and "Ganzes Jahr" — has them before it is opened.
            viewModelScope.launch(Work.reading) {
                // Up to forty weeks, and nobody waits for them: after everything else, and only while nothing moves.
                Calm.awaitLong(5_000)
                runCatching {
                    calc.refreshCalendar(
                        context = context,
                        studentId = session.studentId,
                        year = year,
                        fetchWeek = { monday ->
                            Calm.awaitLong(400)
                            untisClient.timetable(session, session.studentId, monday)
                        },
                        extraWeeks = calc.absenceWeeks(list),
                        whole = true,
                        atOnce = 2,
                    )
                }.onSuccess { note() }
            }
        }
    }

    private suspend fun preloadTimetable(session: UserSession) {
        val monday = dev.plattnericus.pokyh.core.util.schoolWeekMonday()
        for (w in 0..1) {
            val m = monday.plus(w * 7, DateTimeUnit.DAY)
            runCatching {
                offlineStore.load("tt-${session.studentId}-$m", ListSerializer(TimetableEntry.serializer())) {
                    untisClient.timetable(session, session.studentId, m.toString())
                }
            }
        }
    }

    /** This week's lessons, kept for the Stundenplan. A WebUntis session that has ended shows itself here. */
    private suspend fun loadThisWeek(session: UserSession) {
        val monday = SchoolDates.mondayIso()
        try {
            offlineStore.load(
                key = "tt-${session.studentId}-$monday",
                serializer = ListSerializer(TimetableEntry.serializer()),
            ) { untisClient.timetable(session, session.studentId, monday) }
        } catch (e: AppError) {
            if (e.isSessionExpired) withContext(kotlinx.coroutines.Dispatchers.Main) { appState.handleSessionExpired() }
        } catch (_: Exception) {
            // Offline: the Stundenplan says so where it matters.
        }
    }

    private suspend fun loadGrades(session: UserSession) {
        _state.update { it.copy(loadingGrades = true) }
        // The year's subject colours from the stored grades at once, before the timetable draws.
        runCatching {
            offlineStore.peek("grades-${session.studentId}-${SchoolDates.currentSchoolYear}", ListSerializer(SubjectGrades.serializer()))
        }.getOrNull()?.let { stored -> dev.plattnericus.pokyh.ui.theme.SubjectHues.setYear(stored.value.map { it.subjectName }) }
        try {
            // Same key as the Noten tab, so either screen having loaded online is enough.
            val subjects = offlineStore.load(
                key = "grades-${session.studentId}-${SchoolDates.currentSchoolYear}",
                serializer = ListSerializer(SubjectGrades.serializer()),
            ) { untisClient.grades(session, session.studentId, null) }.value
            // Subject colours for the whole year (SubjectHues.setYear), and the grading scale.
            untisClient.updateGradeScale(session, subjects, SchoolDates.currentSchoolYear, true, offlineStore)
            dev.plattnericus.pokyh.ui.theme.SubjectHues.setYear(subjects.map { it.subjectName })
            dev.plattnericus.pokyh.core.util.GradeEntryOrder.observe(subjects)
            // As on the web's Home (home/page.tsx parseGrades): the grades entered last, newest
            // first — not the latest exam dates (GradeEntryOrder, the web's lib/grade-order.ts).
            val items = subjects.flatMap { subj -> subj.grades.filter { it.markDisplayValue != 0.0 }.map { subj to it } }
                .sortedWith(dev.plattnericus.pokyh.core.util.GradeEntryOrder.comparator<Pair<SubjectGrades, GradeEntry>> { it.second })
                .take(3)
                .map { (subj, g) ->
                    RecentGrade(id = g.id, subject = subj.subjectName, value = g.markDisplayValue, date = g.date, examType = g.examType, lessonId = subj.lessonId)
                }
            val counted = subjects.flatMap { s -> s.grades }.weighted()
            _state.update {
                it.copy(
                    gradeAverage = if (counted.isEmpty()) null else GradeMath.mean(counted),
                    subjectCount = subjects.size,
                )
            }
            _state.update { it.copy(recentGrades = items, loadingGrades = false, gradesUnavailable = false) }
        } catch (e: Exception) {
            _state.update { it.copy(loadingGrades = false, gradesUnavailable = it.recentGrades.isEmpty()) }
        }
    }

    /**
     * The next exam that is not over yet — by date *and* time. One that already ended today is
     * skipped, so with two exams on one day the second takes over once the first is done.
     */
    private fun nextUpcomingExam(exams: List<TimetableEntry>): TimetableEntry? {
        val today = SchoolDates.todayNum()
        val minute = SchoolDates.minuteNow()
        return exams
            .filter { it.isExam && !it.isCancelled }
            .filter { it.date > today || (it.date == today && Fmt.minutes(it.endTime) > minute) }
            .sortedWith(compareBy({ it.date }, { it.startTime }))
            .firstOrNull()
    }

    /** No dedicated `upcomingExams` endpoint on the Android client — samples the next six weeks'
     * timetables in parallel and keeps the earliest `isExam` entry, mirroring what
     * `UntisClient.swift`'s `upcomingExams` (start = today, end = +40 days) resolves to. */
    private suspend fun loadExams(session: UserSession) {
        try {
            val today = SchoolDates.todayNum()
            val startMonday = mondayOfWeek(todayLocalDate())
            // Three weeks, as the web: an exam further away is not the next thing to prepare for.
            val weekStarts = (0..2).map { startMonday.plus(it * 7, DateTimeUnit.DAY) }
            val weeks = coroutineScope {
                weekStarts.map { monday ->
                    async {
                        // Shares the Stundenplan tab's per-week cache key, so offline this sees
                        // every week that was ever opened there.
                        runCatching {
                            offlineStore.load(
                                key = "tt-${session.studentId}-$monday",
                                serializer = ListSerializer(TimetableEntry.serializer()),
                            ) { untisClient.timetable(session, session.studentId, monday.toString()) }
                        }.getOrNull()
                    }
                }.awaitAll()
            }
            // The exam list (next 14 days) beside the timetable, as the web: a list-only exam counts too.
            val listed = runCatching {
                val until = java.time.LocalDate.now().plusDays(14)
                untisClient.exams(session, today, until.year * 10000 + until.monthValue * 100 + until.dayOfMonth)
            }.getOrDefault(emptyList())
            examCandidates = (weeks.filterNotNull().flatMap { it.value }.filter { it.isExam && it.date >= today } + listed.filter { it.date >= today })
                .distinctBy { "${it.date}-${it.startTime}-${it.subjectName}" }
            val next = nextUpcomingExam(examCandidates)
            val unknown = weeks.any { it == null || (it.stale && it.value.isEmpty()) }
            _state.update {
                it.copy(
                    nextExam = next,
                    examsLoaded = true,
                    examsUnknown = unknown,
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(examsLoaded = true, examsUnknown = true) }
        }
    }

    private suspend fun loadMensa(force: Boolean = false) {
        _state.update { it.copy(loadingMensa = true) }
        try {
            val mensa = backendClient.dishesWithFreshness(force)
            val week = mensaWeek(mensa.dishes)
            _state.update {
                it.copy(
                    mensaWeek = week,
                    mensaThisWeek = week.any { day -> day.isToday },
                    loadingMensa = false,
                    mensaSavedAt = mensa.savedAt,
                    mensaStale = mensa.stale,
                )
            }
            loadDishRatings(week.flatMap { day -> day.dishes }.map { dish -> dish.id })
            // Home shows three dishes per day at thumbnail size; the Mensa tab and the dish
            // sheet show the same photos full-width. Pulling them now — while this screen is
            // already talking to the server — is what makes those screens instant, and what
            // leaves them with pictures at all when the connection is gone later.
            // The sizes the screens draw (DishImages): every plate's small copy, Home's large
            // one and the next dish's, so each screen finds its own address in the cache.
            val photos = week.flatMap { day -> day.dishes }.mapNotNull { it.imageUrl }
            imagePrefetcher.prefetch(photos.mapNotNull { dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.PLATE) })
            imagePrefetcher.prefetch(week.take(1).flatMap { day -> day.dishes }.mapNotNull { it.imageUrl }.flatMap { listOfNotNull(dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.CARD), dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.TABLE)) })
        } catch (e: Exception) {
            _state.update { it.copy(loadingMensa = false) }
        }
    }

    /** The star averages for the week's dishes in one batch call, so the home strip can show a
     * rating per dish without a request per card. Needs a POKYH backend token; without one the
     * cards simply show no stars. */
    private suspend fun loadDishRatings(ids: List<String>) {
        val unique = ids.distinct()
        val token = appState.session.value?.apiToken
        if (unique.isEmpty() || token == null) {
            // Nothing to fetch, or no backend token to fetch it with — either way the stars are
            // as resolved as they are going to get, so stop the placeholder. Offline, show the
            // stars stored last time and mark the rest unknown rather than unrated.
            val offline = token == null && appState.isOffline.value
            val stored = if (offline) backendClient.storedRatings(unique) else emptyMap()
            _state.update {
                it.copy(dishRatings = stored + it.dishRatings, loadingDishRatings = false, dishRatingsUnavailable = offline)
            }
            return
        }
        // Whatever the shared cache already knows, immediately — the Mensa tab and Home look at
        // the same dishes, so arriving from there usually means the stars are already known.
        val cached = backendClient.cachedRatings(unique)
        if (cached.isNotEmpty()) {
            _state.update { it.copy(dishRatings = it.dishRatings + cached, loadingDishRatings = false) }
        }
        runCatching { backendClient.dishRatingsBatch(unique, token) }
            .onSuccess { batch ->
                _state.update {
                    it.copy(dishRatings = it.dishRatings + batch, loadingDishRatings = false, dishRatingsUnavailable = false)
                }
            }
            .onFailure {
                val stored = backendClient.storedRatings(unique)
                _state.update {
                    it.copy(dishRatings = stored + it.dishRatings, loadingDishRatings = false, dishRatingsUnavailable = true)
                }
            }
    }

    // ── Mensa-Wochenlogik ────────────────────────────────────────────────────

    /** One weekday column of the home screen's menu strip. */
    data class MensaWeekDay(
        val date: LocalDate,
        val weekday: String,
        /** `dd.MM.` — the date is spelled out on every card, so no column is ambiguous. */
        val dateLabel: String,
        val isToday: Boolean,
        val isPast: Boolean,
        val dishes: List<Dish>,
    )

    /**
     * Monday–Friday of the current week — and from Saturday on, of the *next* one, because a
     * menu for a week that is already over is never the answer to "what's for lunch".
     *
     * Days without a menu are kept rather than dropped: the strip is a week, and a gap in it is
     * information ("no menu on Wednesday"), not something to hide by shifting the other days.
     */
    private fun mensaWeek(dishes: List<Dish>): List<MensaWeekDay> {
        val today = todayLocalDate()
        // The days with a menu from today on, in order (web lib/mensa.ts `upcomingDays`): with
        // nothing left this week, the next day with dishes — next Monday, say — still shows.
        val byDay = sortedMapOf<LocalDate, MutableList<Dish>>()
        for (dish in dishes) {
            val date = runCatching { LocalDate.parse(dish.date.take(10)) }.getOrNull() ?: continue
            // What is eaten next: not on a day without school.
            if (date < today || dish.noSchool) continue
            byDay.getOrPut(date) { mutableListOf() }.add(dishRatingsLive.commentCounts.value.on(dish))
        }

        return byDay.keys.map { date ->
            MensaWeekDay(
                date = date,
                weekday = I18n.s.common.weekdays[date.dayOfWeek.ordinal],
                dateLabel = "%02d.%02d.".format(date.day, date.month.number),
                isToday = date == today,
                isPast = date < today,
                dishes = byDay[date].orEmpty(),
            )
        }
    }

}
