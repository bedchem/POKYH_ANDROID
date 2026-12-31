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
import dev.plattnericus.pokyh.data.untis.storedGradeScale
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
        /** The photos of the dishes on the page are in the memory, or will not come. */
        val photosRead: Boolean = false,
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
        val reportKnown: Boolean = false,
        /** The absences tile's small print: the rate and the hours missed (see loadAbsenceNote). */
        val absenceNote: String? = null,
        val absencesKnown: Boolean = false,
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
    ) {
        /** Everything the page shows is there, or is known not to come: the app opens with it (core/calm/FirstPage.kt). */
        val whole: Boolean
            get() = error != null || !loadingMensa && (mensaWeek.next() == null || photosRead && !loadingDishRatings) &&
                (session?.hasUntis == false || !loadingGrades && examsLoaded && !loadingMessages && todosLoaded && remindersLoaded && reportKnown && absencesKnown)
    }

    private val _state = MutableStateFlow(UiState(session = appState.session.value))

    /** What was read for [account] is shown only while that one is open: after a change of accounts, answers to the one before still arrive. */
    private inline fun show(account: UserSession?, change: (UiState) -> UiState) =
        _state.update { if (it.session?.username == account?.username) change(it) else it }

    /** Every exam from the sampled weeks; [nextUpcomingExam] picks against the clock. */
    @Volatile private var examCandidates: List<TimetableEntry> = emptyList()

    // Ten answers arrive in the first second: the page is drawn anew for all of them together.
    /** The day it is, also after midnight in an app that stayed open. */
    val day = appState.day
    val uiState: StateFlow<UiState> = _state.calmly().stateIn(viewModelScope, SharingStarted.Eagerly, _state.value)

    init {
        viewModelScope.launch {
            appState.session.collect { s ->
                val before = _state.value.session
                if (s == null || before == null || s.username == before.username) {
                    _state.update { it.copy(session = s) }
                } else {
                    // Another account: the page begins anew, with nothing of the one before.
                    examCandidates = emptyList()
                    absenceNews?.cancel()
                    _state.value = UiState(session = s).withPending(outbox.pending.value)
                    launch { loadAll() }
                }
            }
        }
        viewModelScope.launch { loadAll() }
        // Read here: this phone's copy knows it too, or the app would open with it as new again.
        viewModelScope.launch {
            appState.readMessages.collect { ids ->
                val session = appState.session.value ?: return@collect
                val kept = offlineStore.peek(inboxKey(session), inboxSerializer)?.value ?: return@collect
                val list = kept.map { if (it.id in ids) it.copy(isRead = true) else it }
                offlineStore.save(inboxKey(session), list, inboxSerializer)
                show(session) { it.copy(recentMessages = list) }
            }
        }
        viewModelScope.launch {
            appState.blockedPeople.collect {
                blocked = it
                if (_state.value.remindersLoaded) showReminders(_state.value.session, readReminders)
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
                    loadDishRatings(appState.session.value, _state.value.mensaWeek)
                }
            }
        }
        // An offline session (no WebUntis token: the unlock lost the race to WebUntis) that the
        // background sign-in just upgraded: everything from WebUntis — grades, exams, the
        // absence note and whether "Abwesenheit melden" shows — loads for real now. Before, it
        // stayed on the offline result until the app was restarted.
        viewModelScope.launch {
            var before = appState.session.value?.username
            appState.session
                // The Digitales Register has no WebUntis token: there the POKYH one counts.
                .map { it?.username to (if (it?.isRegister == true) it.apiToken != null else it?.bearerToken?.isNotEmpty()) }
                .distinctUntilChanged()
                .drop(1)
                .collect { (username, hasToken) ->
                    // Another account loads by itself (see above).
                    val same = username == before
                    before = username
                    if (same && hasToken == true) loadAll()
                }
        }
        // Queued Todos/Erinnerungen: count them, and reload once one has gone out.
        viewModelScope.launch {
            outbox.pending.collect { items ->
                val before = _state.value
                val now = before.withPending(items)
                _state.update { it.withPending(items) }
                if (now.pendingTodos < before.pendingTodos || now.pendingReminders < before.pendingReminders) loadBackendWidgets()
            }
        }
    }

    private fun UiState.withPending(items: List<OutboxItem>): UiState {
        val user = session?.username?.trim()?.lowercase()
        val mine = items.filter { it.username == user }
        return copy(pendingTodos = mine.count { it.kind == OutboxItem.Kind.Todo }, pendingReminders = mine.count { it.kind == OutboxItem.Kind.Reminder })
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
        offlineStore.peek(todoKey, todoSerializer)?.let { showTodos(stored, it.value) }
        offlineStore.peek(reminderKey, reminderSerializer)?.let { showReminders(stored, it.value) }
        // The sign-in is still on its way: its token starts this again (see above).
        if (stored.apiToken == null && appState.catchingUp.value && appState.awaitApiToken() != null) return

        val session = appState.session.value ?: return
        val token = session.apiToken
        val classId = session.classId
        coroutineScope {
            launch {
                showTodos(
                    session,
                    if (token == null) offlineStore.peek(todoKey, todoSerializer)?.value
                    else runCatching { offlineStore.load(todoKey, todoSerializer) { backendClient.todos(session.username, token) }.value }.getOrNull(),
                )
            }
            launch {
                showReminders(
                    session,
                    if (token == null || classId == null) offlineStore.peek(reminderKey, reminderSerializer)?.value
                    else runCatching { offlineStore.load(reminderKey, reminderSerializer) { backendClient.reminders(classId, token) }.value }.getOrNull(),
                )
            }
        }
    }

    private fun showTodos(account: UserSession?, todos: List<ApiTodo>?) = show(account) {
        it.copy(openTodos = todos.orEmpty().filter { t -> !t.done }, todosLoaded = true, todosUnavailable = todos == null)
    }

    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var readReminders: List<ApiReminder>? = null

    /** Only what is still to come, as on the web's tile, and nothing of blocked people. */
    private fun showReminders(account: UserSession?, reminders: List<ApiReminder>?) {
        if (_state.value.session?.username != account?.username) return
        readReminders = reminders
        val now = java.time.Instant.now()
        val ahead = visibleReminders(reminders.orEmpty(), blocked)
            .filter { r -> dev.plattnericus.pokyh.ui.reminders.parseRemindAt(r.remindAt)?.let { !it.isBefore(now) } ?: true }
        show(account) { it.copy(upcomingReminders = ahead, remindersLoaded = true, remindersUnavailable = reminders == null) }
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
        val session = appState.session.value
        show(session) { it.copy(error = null) }
        try {
            coroutineScope {
                // Mensa kommt aus dem Backend -> immer; Stundenplan/Noten/Prüfungen nur mit
                // verknüpftem WebUntis-Konto.
                val mensaJob = async { loadMensa(session, force) }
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
                    launch {
                        offlineStore.mayReportAbsence(session, untisClient) { may -> show(session) { it.copy(canReport = may, reportKnown = true) } }
                        show(session) { it.copy(reportKnown = true) }
                    }
                    weekJob.await()
                    gradesJob.await()
                    examsJob.await()
                    absencesJob.await()
                    messagesJob.await()
                } else {
                    show(session) { it.copy(loadingGrades = false, examsLoaded = true, loadingMessages = false) }
                }
                mensaJob.await()
                backendJob.await()
            }
        } catch (e: Exception) {
            show(session) { it.copy(error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError) }
        }
    }

    /**
     * The absences tile's small print, as on the web: the rate and the hours missed when
     * Abwesenheiten has worked them out for this year's absences ([AbsenceCalc]), the hours alone
     * otherwise. Shown from the stored copy first.
     */
    /** The inbox, as Nachrichten keeps it (same key), the stored copy first. */
    private suspend fun loadMessages(session: UserSession) {
        val key = inboxKey(session)
        runCatching { offlineStore.peek(key, inboxSerializer) }.getOrNull()?.let { c ->
            appState.inboxRead(session.username, c.value)
            show(session) { it.copy(recentMessages = c.value, loadingMessages = false) }
        }
        val fresh = runCatching {
            offlineStore.load(key, inboxSerializer) { untisClient.messages(session, dev.plattnericus.pokyh.data.model.MessageFolder.Inbox) }.value
        }.getOrNull()
        if (fresh != null) appState.inboxRead(session.username, fresh)
        show(session) {
            if (fresh != null) it.copy(recentMessages = fresh, loadingMessages = false, messagesUnavailable = false)
            else it.copy(loadingMessages = false, messagesUnavailable = it.recentMessages.isEmpty())
        }
    }

    private fun inboxKey(session: UserSession) = "messages-${session.username.lowercase()}-${dev.plattnericus.pokyh.data.model.MessageFolder.Inbox.rawValue}"
    private val inboxSerializer get() = ListSerializer(dev.plattnericus.pokyh.data.model.MessagePreview.serializer())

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
            show(session) { it.copy(absenceNote = text, absencesKnown = true) }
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
        show(session) { it.copy(absencesKnown = true) }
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
        // Same key as the Noten tab, so either screen having loaded online is enough.
        val year = SchoolDates.currentSchoolYear
        val key = "grades-${session.studentId}-$year"
        val serializer = ListSerializer(SubjectGrades.serializer())
        // What this phone kept, at once, in its colours.
        if (_state.value.loadingGrades) runCatching {
            offlineStore.peek(key, serializer)?.value?.let { kept ->
                storedGradeScale(session, kept, year, offlineStore)
                showGrades(session, kept)
            }
        }
        try {
            val subjects = offlineStore.load(key, serializer) { untisClient.grades(session, session.studentId, null) }.value
            untisClient.updateGradeScale(session, subjects, year, true, offlineStore)
            dev.plattnericus.pokyh.core.util.GradeEntryOrder.observe(subjects)
            showGrades(session, subjects)
        } catch (e: Exception) {
            show(session) { it.copy(loadingGrades = false, gradesUnavailable = it.recentGrades.isEmpty()) }
        }
    }

    private fun showGrades(session: UserSession, subjects: List<SubjectGrades>) {
        // Subject colours for the whole year, before the timetable draws.
        dev.plattnericus.pokyh.ui.theme.SubjectHues.setYear(subjects.map { it.subjectName })
        // As on the web's Home (home/page.tsx parseGrades): the grades entered last, newest
        // first — not the latest exam dates (GradeEntryOrder, the web's lib/grade-order.ts).
        val items = subjects.flatMap { subj -> subj.grades.filter { it.markDisplayValue != 0.0 }.map { subj to it } }
            .sortedWith(dev.plattnericus.pokyh.core.util.GradeEntryOrder.comparator<Pair<SubjectGrades, GradeEntry>> { it.second })
            .take(3)
            .map { (subj, g) ->
                RecentGrade(id = g.id, subject = subj.subjectName, value = g.markDisplayValue, date = g.date, examType = g.examType, lessonId = subj.lessonId)
            }
        val counted = subjects.flatMap { s -> s.grades }.weighted()
        show(session) {
            it.copy(
                gradeAverage = if (counted.isEmpty()) null else GradeMath.mean(counted), subjectCount = subjects.size,
                recentGrades = items, loadingGrades = false, gradesUnavailable = false,
            )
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
            val listKey = "examlist-${session.studentId}"
            val serializer = ListSerializer(TimetableEntry.serializer())
            // What this phone kept, at once, where it says for certain what comes next.
            if (!_state.value.examsLoaded) runCatching {
                val kept = weekStarts.map { offlineStore.peek("tt-${session.studentId}-$it", serializer)?.value }
                val listed = offlineStore.peek(listKey, serializer)?.value ?: return@runCatching
                val certain = kept.takeWhile { it != null }.filterNotNull()
                val candidates = examsAhead(certain.flatten(), listed, today)
                val next = nextUpcomingExam(candidates)
                val until = weekStarts[0].plus(certain.size * 7, DateTimeUnit.DAY)
                if (certain.size == kept.size || next != null && next.date < until.year * 10000 + until.month.number * 100 + until.day) {
                    showExams(session, candidates, unknown = false)
                }
            }
            val weeks = coroutineScope {
                weekStarts.map { monday ->
                    async {
                        // Shares the Stundenplan tab's per-week cache key, so offline this sees
                        // every week that was ever opened there.
                        runCatching {
                            offlineStore.load(
                                key = "tt-${session.studentId}-$monday",
                                serializer = serializer,
                            ) { untisClient.timetable(session, session.studentId, monday.toString()) }
                        }.getOrNull()
                    }
                }.awaitAll()
            }
            // The exam list (next 14 days) beside the timetable, as the web: a list-only exam counts too.
            val listed = runCatching {
                val until = java.time.LocalDate.now().plusDays(14)
                offlineStore.load(listKey, serializer) { untisClient.exams(session, today, until.year * 10000 + until.monthValue * 100 + until.dayOfMonth) }.value
            }.getOrDefault(emptyList())
            showExams(
                session,
                examsAhead(weeks.filterNotNull().flatMap { it.value }, listed, today),
                unknown = weeks.any { it == null || (it.stale && it.value.isEmpty()) },
            )
        } catch (e: Exception) {
            show(session) { it.copy(examsLoaded = true, examsUnknown = true) }
        }
    }

    private fun examsAhead(lessons: List<TimetableEntry>, listed: List<TimetableEntry>, today: Int): List<TimetableEntry> =
        (lessons.filter { it.isExam && it.date >= today } + listed.filter { it.date >= today }).distinctBy { "${it.date}-${it.startTime}-${it.subjectName}" }

    private fun showExams(session: UserSession, exams: List<TimetableEntry>, unknown: Boolean) {
        if (_state.value.session?.username == session.username) examCandidates = exams
        show(session) { it.copy(nextExam = nextUpcomingExam(exams), examsLoaded = true, examsUnknown = unknown) }
    }

    private suspend fun loadMensa(session: UserSession?, force: Boolean): Unit = coroutineScope {
        // What this phone kept, at once. A menu with no day still to come says nothing, unless it is today's.
        if (_state.value.loadingMensa) runCatching { backendClient.cachedMenu() }.getOrNull()?.let { kept ->
            val week = mensaWeek(kept.dishes)
            val fromToday = java.time.Instant.ofEpochMilli(kept.savedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == java.time.LocalDate.now()
            if (week.next() != null || fromToday) {
                showMenu(session, week, kept)
                launch { readPhotos(session, week) }
                showKnownRatings(session, week)
            }
        }
        try {
            val mensa = backendClient.dishesWithFreshness(force)
            val week = mensaWeek(mensa.dishes)
            showMenu(session, week, mensa)
            // Home shows three dishes per day at thumbnail size; the Mensa tab and the dish
            // sheet show the same photos full-width. Pulling them now — while this screen is
            // already talking to the server — is what makes those screens instant, and what
            // leaves them with pictures at all when the connection is gone later.
            // The sizes the screens draw (DishImages): every plate's small copy, Home's large
            // one and the next dish's, so each screen finds its own address in the cache.
            val photos = week.flatMap { day -> day.dishes }.mapNotNull { it.imageUrl }
            imagePrefetcher.prefetch(photos.mapNotNull { dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.PLATE) })
            imagePrefetcher.prefetch(week.take(1).flatMap { day -> day.dishes }.mapNotNull { it.imageUrl }.flatMap { listOfNotNull(dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.CARD), dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.TABLE)) })
            launch { readPhotos(session, week) }
            loadDishRatings(session, week)
        } catch (e: Exception) {
            show(session) { it.copy(loadingMensa = false) }
        }
    }

    private fun showMenu(session: UserSession?, week: List<MensaWeekDay>, menu: BackendClient.DishesResult) = show(session) {
        it.copy(mensaWeek = week, mensaThisWeek = week.any { day -> day.isToday }, loadingMensa = false, mensaSavedAt = menu.savedAt, mensaStale = menu.stale)
    }

    /** The photos the page draws ([MensaBlock]) into the memory: they are there in the frame the page comes with. */
    private suspend fun readPhotos(session: UserSession?, week: List<MensaWeekDay>) {
        val sizes = dev.plattnericus.pokyh.core.images.DishImages
        imagePrefetcher.read(week.next().shown().mapIndexedNotNull { i, dish -> sizes.url(dish.imageUrl, if (i == 0) sizes.CARD else sizes.PLATE) })
        show(session) { it.copy(photosRead = true) }
    }

    /** The stars this phone knows already; nothing is waited for when those are all the page shows. */
    private suspend fun showKnownRatings(session: UserSession?, week: List<MensaWeekDay>) {
        val ids = week.flatMap { day -> day.dishes }.map { dish -> dish.id }.distinct()
        val stored = backendClient.storedRatings(ids)
        val cached = backendClient.cachedRatings(ids)
        val shown = week.next().shown()
        show(session) {
            val known = stored + it.dishRatings + cached
            it.copy(dishRatings = known, loadingDishRatings = it.loadingDishRatings && shown.any { dish -> dish.id !in known })
        }
    }

    /** The star averages for the week's dishes in one batch call, so the home strip can show a
     * rating per dish without a request per card. Needs a POKYH backend token; without one the
     * cards simply show no stars. */
    private suspend fun loadDishRatings(session: UserSession?, week: List<MensaWeekDay>) {
        val unique = week.flatMap { day -> day.dishes }.map { dish -> dish.id }.distinct()
        if (unique.isEmpty()) return
        showKnownRatings(session, week)
        // The sign-in is still on its way: its token starts this again (see above).
        if (session?.apiToken == null && appState.catchingUp.value && appState.awaitApiToken() != null) return
        val token = appState.session.value?.apiToken
        if (token == null) {
            // Without a token the stars are as resolved as they are going to get, so stop the
            // placeholder. Offline, the ones not stored are unknown rather than unrated.
            val away = appState.isOffline.value || appState.catchingUp.value
            show(session) { it.copy(loadingDishRatings = false, dishRatingsUnavailable = away) }
            return
        }
        runCatching { backendClient.dishRatingsBatch(unique, token) }
            .onSuccess { batch ->
                show(session) {
                    it.copy(dishRatings = it.dishRatings + batch, loadingDishRatings = false, dishRatingsUnavailable = false)
                }
            }
            .onFailure {
                show(session) { it.copy(loadingDishRatings = false, dishRatingsUnavailable = true) }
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

/** The day the page shows: today, or the next one with a menu. */
internal fun List<HomeViewModel.MensaWeekDay>.next(): HomeViewModel.MensaWeekDay? = firstOrNull { !it.isPast && it.dishes.isNotEmpty() }

/** Its dishes on the page: the first one large, the others as rows. */
internal fun HomeViewModel.MensaWeekDay?.shown(): List<Dish> = this?.dishes.orEmpty().take(3)
