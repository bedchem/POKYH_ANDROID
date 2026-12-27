package dev.plattnericus.pokyh.ui.absences

import dev.plattnericus.pokyh.state.Feedback
import kotlinx.coroutines.withContext
import dev.plattnericus.pokyh.core.calm.Work
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.mondayOfWeek
import dev.plattnericus.pokyh.core.util.toYyyyMMdd
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.AbsenceMeta
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.SchoolYears
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AbsenceReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer

// The missed minutes and the rate are worked out as on the web — see [AbsenceCalc].

/**
 * Missed lesson time, as the web shows it: the minutes are real clock time spent in lessons
 * (breaks are never counted), so they are shown in 60-minute hours — Mo 07:50-16:45 minus 1h 15m
 * of breaks is 7h 40m, not "9h 10m" in 50-minute units. exact = true -> "Xh Ym" (0m omitted);
 * false -> rounded hours "Xh".
 */
fun formatAbsenceMinutes(m: Int, exact: Boolean): String {
    if (!exact) return "${Math.round(m / 60.0)}h"
    val h = m / 60
    val min = m % 60
    return if (min == 0) "${h}h" else "${h}h ${min}m"
}

data class MonthGroup(val id: String, val label: String, val entries: List<AbsenceEntry>, val totalMinutes: Int)

/** Gruppiert nach Jahr-Monat des Startdatums, absteigend sortiert; "Oktober 2026" in der Sprache der App. */
fun groupAbsencesByMonth(entries: List<AbsenceEntry>, minutesMap: Map<Int, Int>): List<MonthGroup> {
    val months = dev.plattnericus.pokyh.core.i18n.I18n.s.common.months
    val map = linkedMapOf<String, MutableList<AbsenceEntry>>()
    for (e in entries) {
        val s = e.startDate.toString()
        if (s.length != 8) continue
        val key = "${s.substring(0, 4)}-${s.substring(4, 6)}"
        map.getOrPut(key) { mutableListOf() }.add(e)
    }
    return map.map { (key, es) ->
        val parts = key.split("-")
        val year = parts[0]
        val month = (parts[1].toIntOrNull() ?: 1).coerceIn(1, 12)
        // What WebUntis counted; nothing where it didn't say (as the rows and the web).
        val total = es.sumOf { minutesMap[it.id] ?: 0 }
        val name = months[month - 1].replaceFirstChar { it.uppercase() }
        MonthGroup(id = key, label = "$name $year", entries = es, totalMinutes = total)
    }.sortedByDescending { it.id }
}

/**
 * The newest excuse message that covers this absence, if one was sent (the web's
 * `sentExcuseFor`). It counts when its span overlaps the absence, so a school shortening the
 * absence afterwards doesn't lose it.
 */
fun sentExcuseFor(a: AbsenceEntry, excuses: List<UntisClient.SentExcuse>): UntisClient.SentExcuse? {
    val span = dev.plattnericus.pokyh.data.untis.ExcuseMessage.span(a)
    var found: UntisClient.SentExcuse? = null
    for (e in excuses) {
        if (e.start < span.end && e.end > span.start && (found == null || e.sentAt > found.sentAt)) found = e
    }
    return found
}
/** Port of `AbsencesView`'s `@State`/`load()` (AbsencesView.swift). */
@HiltViewModel
class AbsencesViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val appState: AppState,
    private val untisClient: UntisClient,
    /** Excusing, reporting, the sent excuses and the letter: through pokyh-backend where it can ([AppState.backendOrDevice]). */
    private val viaBackend: dev.plattnericus.pokyh.data.backend.UntisViaBackend,
    private val offlineStore: OfflineStore,
    private val schoolYears: SchoolYears,
) : ViewModel() {

    /** An account of the Digitales Register: no excuse letter, no reporting or excusing from here. */
    val register: Boolean get() = appState.session.value?.isRegister == true

    private val _year = MutableStateFlow(SchoolDates.currentSchoolYear)
    val year: StateFlow<Int> = _year.asStateFlow()

    /** The school years to pick, newest first ([SchoolYears]). */
    val availableYears: StateFlow<List<Int>> = schoolYears.years(_year).stateIn(viewModelScope, SharingStarted.Eagerly, schoolYears.first(_year.value))

    private val _exact = MutableStateFlow(false)
    val exact: StateFlow<Boolean> = _exact.asStateFlow()

    private val _absences = MutableStateFlow<List<AbsenceEntry>>(emptyList())
    val absences: StateFlow<List<AbsenceEntry>> = _absences.asStateFlow()

    /** The missed minutes and the rate, as the web works them out ([AbsenceCalc]). */
    private val _figures = MutableStateFlow(AbsenceCalc.figures(emptyList(), null, null, SchoolDates.currentSchoolYear))
    val figures: StateFlow<AbsenceCalc.Figures> = _figures.asStateFlow()

    /** The timetable's weeks are being loaded for the rate. */
    private val _calcBusy = MutableStateFlow(false)
    val calcBusy: StateFlow<Boolean> = _calcBusy.asStateFlow()

    /** The rate against the lessons so far (false) or every lesson of the school year (true). */
    private val _wholeYear = MutableStateFlow(false)
    val wholeYear: StateFlow<Boolean> = _wholeYear.asStateFlow()

    private var calendar: AbsenceCalc.LessonCalendar? = null
    private var official: List<AbsenceCalc.OfficialMinute>? = null

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                appState.reconnect()
                checkCanReport()
                loadExcuses()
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

    // ── Melden, entschuldigen, Entschuldigungsschreiben ─────────────────────
    // Like WebUntis: only who may report absences (guardians, students of age) reports and
    // excuses them, decided by WebUntis' own flag (UntisClient.canReportAbsence).

    private val _canReport = MutableStateFlow(false)
    val canReport: StateFlow<Boolean> = _canReport.asStateFlow()

    /** One open report or excuse sheet: WebUntis' reasons and presets, then the save. */
    data class FormState(
        val meta: AbsenceMeta? = null,
        val metaFailed: Boolean = false,
        /** Today's first and last lesson (HHMM), when WebUntis gives no preset range. */
        val todayRange: Pair<Int, Int>? = null,
        /** The class teacher an excuse goes to (one, never the deputy); null while loading. */
        val teachers: List<String>? = null,
        /** WebUntis wouldn't say who the class teachers are (the excuse may still go through). */
        val teachersFailed: Boolean = false,
        /** WebUntis names class teachers, but not which of them is the class teacher proper. */
        val teacherUnclear: Boolean = false,
        val saving: Boolean = false,
        val error: String? = null,
        val done: Boolean = false,
        /** What a sent excuse did: to whom, and whom it missed. */
        val excuse: UntisClient.ExcuseResult? = null,
        /** The register: the absences a reason could not be saved with. */
        val registerFailed: List<String> = emptyList(),
    )

    private val _form = MutableStateFlow(FormState())
    val form: StateFlow<FormState> = _form.asStateFlow()

    data class LetterState(val loading: Boolean = false, val error: String? = null)

    private val _letter = MutableStateFlow(LetterState())
    val letter: StateFlow<LetterState> = _letter.asStateFlow()

    // Excuses sent to the class teachers, from "Gesendet" (stored copy first), and those sent
    // just now; what "Gesendet" has wins, it knows the message to open.
    private val _excuses = MutableStateFlow<List<UntisClient.SentExcuse>>(emptyList())
    private val _sentNow = MutableStateFlow<List<UntisClient.SentExcuse>>(emptyList())
    val excuses: StateFlow<List<UntisClient.SentExcuse>> = combine(_excuses, _sentNow) { stored, now ->
        stored + now.filter { n -> stored.none { it.start == n.start && it.end == n.end } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // After the flows above: init blocks run in declaration order.
    init {
        load()
        viewModelScope.launch { schoolYears.load() }
        checkCanReport()
        loadExcuses()
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { load(); checkCanReport(); loadExcuses() } }
        // Opened while the unlock was still offline (the saved session has no WebUntis token, so
        // the list, the report button and the excuses all came back empty): once the background
        // sign-in brings the token, load them for real instead of waiting for an app restart.
        viewModelScope.launch {
            appState.session
                // The Digitales Register has no WebUntis token: there the POKYH one counts.
                .map { it?.username to (if (it?.isRegister == true) it.apiToken != null else it?.bearerToken?.isNotEmpty()) }
                .distinctUntilChanged()
                .drop(1)
                .collect { (_, hasToken) ->
                    if (hasToken == true) {
                        load()
                        checkCanReport()
                        loadExcuses()
                    }
                }
        }
    }

    private fun checkCanReport() {
        val session = appState.session.value ?: return
        if (!session.hasUntis || appState.isOffline.value) return
        viewModelScope.launch { offlineStore.mayReportAbsence(session, untisClient) { _canReport.value = it } }
    }

    /** Not needed for the list itself, so it never holds it up; without it the buttons simply stay. */
    private fun loadExcuses() {
        val session = appState.session.value ?: return
        if (!session.hasUntis) return
        viewModelScope.launch {
            val key = "excuses-${session.studentId}"
            val serializer = ListSerializer(UntisClient.SentExcuse.serializer())
            runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.let { _excuses.value = it.value }
            runCatching {
                offlineStore.load(key, serializer) {
                    appState.backendOrDevice({ token -> viaBackend.sentExcuses(session, token) }) { untisClient.sentExcuses(session) }
                }
            }
                .getOrNull()?.let { _excuses.value = it.value }
        }
    }

    /** A fresh form: reasons and presets from WebUntis, today's lessons from the stored week. */
    fun openForm(forExcuse: Boolean = false) {
        val session = appState.session.value ?: return
        _form.value = FormState()
        viewModelScope.launch {
            val meta = runCatching {
                appState.backendOrDevice({ token -> viaBackend.absenceMeta(session, token) }) { untisClient.absenceMeta(session) }
            }.getOrNull()
            val today = dev.plattnericus.pokyh.core.util.todayLocalDate()
            val week = runCatching {
                offlineStore.peek(
                    key = "tt-${session.studentId}-${mondayOfWeek(today)}",
                    serializer = ListSerializer(TimetableEntry.serializer()),
                )?.value
            }.getOrNull().orEmpty()
            val lessons = week.filter { it.date == today.toYyyyMMdd() && !it.isCancelled }
            val range = if (lessons.isEmpty()) null else lessons.minOf { it.startTime } to lessons.maxOf { it.endTime }
            // Without the dialog's meta, the reasons alone (web: a reasons-only request).
            val fallback = if (meta == null) runCatching { untisClient.absenceReasons(session) }.getOrDefault(emptyList()) else emptyList()
            val shownMeta = meta ?: fallback.takeIf { it.isNotEmpty() }?.let { dev.plattnericus.pokyh.data.model.AbsenceMeta(reasons = it, defaultReasonId = null, defaultDate = null, defaultStartTime = null, defaultEndTime = null) }
            _form.value = _form.value.copy(meta = shownMeta, metaFailed = shownMeta == null, todayRange = range)
        }
        // The register keeps the reason with the absence: no class teacher is written to.
        if (forExcuse && !register) {
            viewModelScope.launch {
                val classTeachers = runCatching {
                    untisClient.messageRecipients(session).filter { it.isClassTeacher }.distinctBy { it.id }
                }
                val main = classTeachers.getOrNull()?.let { untisClient.mainClassTeacher(session, it) }
                _form.value = _form.value.copy(
                    teachers = listOfNotNull(main?.name),
                    teachersFailed = classTeachers.isFailure,
                    teacherUnclear = main == null && !classTeachers.getOrNull().isNullOrEmpty(),
                )
            }
        }
    }

    /** Who the absence is reported for (the "Für" row). */
    val personName: String? get() = appState.session.value?.personName

    /** A day's lessons for "Aus Stundenplan wählen": the stored week first, else WebUntis. */
    suspend fun lessonsOn(date: java.time.LocalDate): List<TimetableEntry> {
        val session = appState.session.value ?: return emptyList()
        val monday = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val num = date.year * 10000 + date.monthValue * 100 + date.dayOfMonth
        val week = runCatching {
            offlineStore.load("tt-${session.studentId}-$monday", ListSerializer(TimetableEntry.serializer())) {
                untisClient.timetable(session, session.studentId, monday.toString())
            }.value
        }.getOrDefault(emptyList())
        return week.filter { it.date == num }.distinctBy { it.startTime }.sortedBy { it.startTime }
    }

    fun report(startDate: Int, startTime: Int, endDate: Int, endTime: Int, reasonId: Int, text: String) =
        save { session ->
            appState.backendOrDevice({ token ->
                viaBackend.reportAbsence(session, token, startDate, startTime, endDate, endTime, reasonId, text.trim())
            }) { untisClient.reportAbsence(session, startDate, startTime, endDate, endTime, reasonId, text.trim()) }
        }

    /**
     * "Entschuldigen": a message with the reason and the note to the class teachers, in the app's
     * language (see [UntisClient.excuseByMessage]). The sheet stays open on a partial send, so the
     * names it missed can be read.
     */
    fun excuse(absences: List<AbsenceEntry>, reason: AbsenceReason, text: String) {
        val session = appState.session.value ?: return
        if (_form.value.saving || _form.value.done) return
        _form.value = _form.value.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val lang = I18n.lang.value
                val result = appState.backendOrDevice({ token ->
                    viaBackend.excuse(session, token, absences, reason, text.trim(), lang)
                }) { untisClient.excuseByMessage(session, absences, reason, text.trim(), lang) }
                _form.value = _form.value.copy(saving = false, done = true, excuse = result)
                result.excuse?.let { sent -> _sentNow.value = _sentNow.value + sent }
                // Saved in WebUntis instead (no message allowed): the absence itself changed.
                if (!result.viaMessage) load() else loadExcuses()
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _form.value = _form.value.copy(
                    saving = false,
                    error = if (e.isSessionExpired) I18n.s.common.sessionExpired else e.message,
                )
            } catch (e: Exception) {
                _form.value = _form.value.copy(saving = false, error = I18n.s.absences.exSendFailed)
            }
        }
    }

    /**
     * The register: a reason saved with the absences, signed with the account's name, a
     * self-declaration (and its detail) where the school uses them. A partial save stays open.
     */
    fun excuseRegister(absences: List<AbsenceEntry>, declaration: AbsenceReason?, reason: String, input: String) {
        val session = appState.session.value ?: return
        if (_form.value.saving || _form.value.done) return
        _form.value = _form.value.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val failed = untisClient.excuseRegisterAbsences(session, absences.map { it.id }, declaration?.id, reason.trim(), input.trim())
                _form.value = _form.value.copy(saving = false, done = true, registerFailed = failed)
                load()
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _form.value = _form.value.copy(saving = false, error = if (e.isSessionExpired) I18n.s.common.sessionExpired else e.message)
            } catch (e: Exception) {
                _form.value = _form.value.copy(saving = false, error = I18n.s.absences.exSendFailed)
            }
        }
    }

    /** Reports success only when WebUntis did, then reloads the list. */
    private fun save(write: suspend (UserSession) -> Unit) {
        val session = appState.session.value ?: return
        if (_form.value.saving || _form.value.done) return
        _form.value = _form.value.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                write(session)
                _form.value = _form.value.copy(saving = false, done = true)
                load()
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _form.value = _form.value.copy(
                    saving = false,
                    error = if (e.isSessionExpired) I18n.s.common.sessionExpired else e.message,
                )
            } catch (e: Exception) {
                _form.value = _form.value.copy(saving = false, error = I18n.s.common.failedLater)
            }
        }
    }

    // ── Löschen ──────────────────────────────────────────────────────────────
    // An upcoming absence that is not excused yet (one reported by mistake) can be deleted: asked
    // once more on its row, then sent. The backend checks the same with WebUntis.

    /** The row being deleted: asked ([busy] false), on its way, or with the reason it failed. */
    data class DeleteState(val id: Int, val busy: Boolean = false, val error: String? = null)

    private val _deleting = MutableStateFlow<DeleteState?>(null)
    val deleting: StateFlow<DeleteState?> = _deleting.asStateFlow()

    /**
     * Whether [a] may be deleted: not begun yet, not excused, and the account may report absences.
     * The register takes back only what was announced ahead, whatever its state.
     */
    fun canDelete(a: AbsenceEntry): Boolean {
        if (!_canReport.value || (if (register) !a.isAnnounced else a.isExcused)) return false
        val now = java.time.LocalDateTime.now()
        val nowNum = (now.year * 10000L + now.monthValue * 100 + now.dayOfMonth) * 10000 + now.hour * 100 + now.minute
        return a.startDate * 10000L + a.startTime > nowNum
    }

    fun askDelete(a: AbsenceEntry) {
        if (_deleting.value?.busy == true) return
        _deleting.value = DeleteState(a.id)
    }

    fun cancelDelete() {
        if (_deleting.value?.busy != true) _deleting.value = null
    }

    fun confirmDelete(a: AbsenceEntry) {
        val session = appState.session.value ?: return
        if (_deleting.value?.busy == true) return
        _deleting.value = DeleteState(a.id, busy = true)
        viewModelScope.launch {
            try {
                appState.backendOrDevice({ token -> viaBackend.deleteAbsences(session, token, listOf(a.id)) }) {
                    untisClient.deleteAbsences(session, listOf(a.id))
                }
                _deleting.value = null
                _absences.value = _absences.value.filterNot { it.id == a.id }
                Feedback.done { it.absenceDeleted }
                recompute()
                load()
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _deleting.value = DeleteState(a.id, error = if (e.isSessionExpired) I18n.s.common.sessionExpired else e.message ?: I18n.s.absences.delFailed)
            } catch (e: Exception) {
                _deleting.value = DeleteState(a.id, error = I18n.s.absences.delFailed)
            }
        }
    }

    fun formError(message: String) {
        _form.value = _form.value.copy(error = message)
    }

    /** The year's excuse letter for its open absences, as WebUntis prints it; [onFile] opens it. */
    fun excuseLetter(onFile: (UntisClient.DownloadedAttachment) -> Unit) {
        val session = appState.session.value ?: return
        if (_letter.value.loading) return
        val y = _year.value
        val open = _absences.value.filter { !it.isExcused }.map { it.id }
        _letter.value = LetterState(loading = true)
        viewModelScope.launch {
            try {
                val start = y * 10000 + 901
                val end = (y + 1) * 10000 + 630
                val name = "${I18n.s.absences.letter} $y-${"%02d".format((y + 1) % 100)}.pdf"
                val file = appState.backendOrDevice({ token ->
                    viaBackend.excuseLetter(session, token, start, end, open, name)
                }) { untisClient.excuseLetter(session, start, end, open) }
                _letter.value = LetterState()
                onFile(file)
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                _letter.value = LetterState(error = e.message)
            } catch (e: Exception) {
                _letter.value = LetterState(error = I18n.s.absences.letterFailed)
            }
        }
    }

    fun toggleExact() {
        _exact.value = !_exact.value
    }

    /** Menu selection ("Button(\"\(y)/\(...)\") { year = y; Task { await load() } }"). */
    fun selectYear(y: Int) {
        if (y == _year.value) return
        _year.value = y
        _wholeYear.value = false
        load()
    }

    fun retry() = load()

    /** "Im Stundenplan ansehen": switch to the Stundenplan tab at the week of [dateNum]. */
    fun openInTimetable(dateNum: Int) = appState.openTimetableAt(dateNum)

    /** A year that is over is the same either way. */
    fun canWhole(): Boolean = _year.value == SchoolDates.currentSchoolYear

    /** The lesson minutes of the whole school year (to June), once every week of it is kept. */
    fun wholeYearMinutes(): Int? = calendar?.takeIf { AbsenceCalc.hasWholeYear(it, _year.value, whole = true) }
        ?.let { AbsenceCalc.possibleMinutes(it, _year.value, whole = true) }?.takeIf { it > 0 }

    /** The lesson minutes so far (to today). */
    fun soFarMinutes(): Int? = calendar?.takeIf { AbsenceCalc.hasWholeYear(it, _year.value, whole = false) }
        ?.let { AbsenceCalc.possibleMinutes(it, _year.value, whole = false) }?.takeIf { it > 0 }

    fun setWholeYear(whole: Boolean) {
        _wholeYear.value = whole
        recompute()
        // The weeks still to come are only loaded for the whole year.
        if (whole && !AbsenceCalc.hasWholeYear(calendar, _year.value, whole = true)) refreshCalendar()
    }

    private var reckoning: kotlinx.coroutines.Job? = null

    private fun recompute() {
        val list = _absences.value
        reckoning?.cancel()
        reckoning = viewModelScope.launch { _figures.value = figuresOf(list) }
    }

    /** A year of lessons against every absence: worked out beside the drawing. */
    private suspend fun figuresOf(list: List<AbsenceEntry>): AbsenceCalc.Figures {
        val cal = calendar
        val minutes = official
        val y = _year.value
        val whole = _wholeYear.value && canWhole()
        val id = appState.session.value?.studentId
        return Work.read {
            AbsenceCalc.figures(list, cal, minutes, y, whole = whole).also {
                if (!whole && id != null) AbsenceCalc.known = AbsenceCalc.Known(id, y, list, minutes, cal, it)
            }
        }
    }

    /** What Start or this page worked out before stands there from the first frame on. */
    private fun showKnown(session: UserSession, y: Int): Boolean {
        val known = AbsenceCalc.known?.takeIf { it.studentId == session.studentId && it.year == y } ?: return false
        if (offlineStore.now<List<AbsenceEntry>>("absences-${session.studentId}-$y")?.value !== known.absences) return false
        calendar = known.calendar
        official = known.official
        _absences.value = known.absences
        _figures.value = known.figures
        _loading.value = false
        return true
    }

    /** The absences together with what they add up to: never one without the other. */
    private suspend fun show(list: List<AbsenceEntry>, y: Int) {
        val figures = figuresOf(list)
        if (y != _year.value) return
        reckoning?.cancel()
        _absences.value = list
        _figures.value = figures
        _loading.value = false
    }

    /** The weeks of the timetable not kept yet, or due again; a few at a time. */
    fun refreshCalendar() {
        val session = appState.session.value ?: return
        val y = _year.value
        viewModelScope.launch {
            _calcBusy.value = true
            try {
                val fresh = AbsenceCalc.refreshCalendar(
                    context = context,
                    studentId = session.studentId,
                    year = y,
                    fetchWeek = { monday -> untisClient.timetable(session, session.studentId, monday) },
                    extraWeeks = AbsenceCalc.absenceWeeks(_absences.value),
                    // The weeks still to come as well, from the start: "Ganzes Jahr" is then
                    // ready the moment it is picked.
                    whole = canWhole(),
                )
                if (y == _year.value) calendar = fresh
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
            } finally {
                _calcBusy.value = false
                if (y == _year.value) recompute()
            }
        }
    }

    private suspend fun loadOfficial(session: UserSession, y: Int) {
        val key = "abstimes-${session.studentId}-$y"
        val serializer = ListSerializer(AbsenceCalc.OfficialMinute.serializer())
        val stored = runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.value
        if (y == _year.value) official = stored
        viewModelScope.launch {
            runCatching {
                offlineStore.load(key, serializer) {
                    untisClient.absenceTimes(session, session.studentId, SchoolDates.yearStart(y).toString(), SchoolDates.yearEnd(y).toString())
                }
            }.getOrNull()?.let { if (y == _year.value) { official = it.value; recompute() } }
        }
    }

    private fun load(): kotlinx.coroutines.Job? {
        val session = appState.session.value ?: return null
        return viewModelScope.launch {
            // An answer for a year no longer picked is dropped.
            val y = _year.value
            val shown = !_refreshing.value && !_wholeYear.value && showKnown(session, y)
            if (!_refreshing.value && !shown) _loading.value = true
            _error.value = null
            // Until every week was looked for, none is missing.
            _calcBusy.value = true
            var weeksNext = false
            try {
                val lessons = withContext(Work.reading) { AbsenceCalc.readCalendar(context, session.studentId, y) }
                if (y != _year.value) return@launch
                calendar = lessons
                loadOfficial(session, y)
                // On screen straight away from the last copy; the request replaces it when it lands.
                if (!shown) runCatching {
                    offlineStore.peek(
                        key = "absences-${session.studentId}-$y",
                        serializer = ListSerializer(AbsenceEntry.serializer()),
                    )
                }.getOrNull()?.let { cached -> if (y == _year.value && cached.value.isNotEmpty()) show(cached.value, y) }
                val parsed = offlineStore.load(
                    key = "absences-${session.studentId}-$y",
                    serializer = ListSerializer(AbsenceEntry.serializer()),
                ) {
                    untisClient.absences(
                        session,
                        session.studentId,
                        SchoolDates.yearStart(y).toString(),
                        SchoolDates.yearEnd(y).toString(),
                    )
                }.value
                if (y != _year.value) return@launch
                show(parsed, y)
                // The rate's whole: the year's lessons from the timetable, kept per week.
                weeksNext = true
                refreshCalendar()
            } catch (e: AppError) {
                if (e.isSessionExpired) appState.handleSessionExpired()
                if (y == _year.value) _error.value = if (e.isSessionExpired) dev.plattnericus.pokyh.core.i18n.I18n.s.common.sessionExpired else e.message
            } catch (e: Exception) {
                if (y == _year.value) _error.value = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
            } finally {
                if (y == _year.value) {
                    _loading.value = false
                    if (!weeksNext) _calcBusy.value = false
                }
            }
        }
    }
}
