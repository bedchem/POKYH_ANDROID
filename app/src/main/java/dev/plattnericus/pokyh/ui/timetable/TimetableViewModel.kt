package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.core.i18n.FeedbackStrings
import dev.plattnericus.pokyh.core.util.SchoolDay
import dev.plattnericus.pokyh.core.calm.calmly
import dev.plattnericus.pokyh.state.Pull
import kotlinx.coroutines.isActive
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.mondayOfWeek
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.LessonDetail
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.shareIcs
import javax.inject.Inject
import kotlinx.coroutines.launch
import kotlinx.datetime.number
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.coroutines.flow.first

/** `TimetableView.Mode` (Woche/Tag segmented control). */
enum class TimetableMode { WEEK, DAY }

/** One week page's load state — mirrors `WeekTimetablePage`'s `entries/loading/error` triple,
 * but cached per [weekOffset] here so paging never re-shows a spinner for an already-loaded week. */
sealed interface WeekPageState {
    data object Loading : WeekPageState
    data class Data(
        val entries: List<TimetableEntry>,
        /** Epoch millis this copy was produced — what the "Stand …" label reads. */
        val savedAt: Long = 0L,
        /** True when WebUntis couldn't be reached and this came off the disk. */
        val stale: Boolean = false,
    ) : WeekPageState
    data class Error(val message: String) : WeekPageState
}

data class TimetableUiState(
    val mode: TimetableMode = TimetableMode.WEEK,
    val weekOffset: Int = 0,
    val selectedDay: Int = 0,
    val exporting: Boolean = false,
)

/** Pager span in weeks. Wide enough that every school year in [SchoolDates.availableYears] is
 * reachable from the year picker (four years back ≈ 210 weeks). Pages are lazy, so it costs nothing. */
const val TIMETABLE_PAGE_SPAN = 220
const val TIMETABLE_PAGE_COUNT = TIMETABLE_PAGE_SPAN * 2 + 1

/** The kinds of other timetable, in the order the picker shows them. */
internal val OTHER_KINDS = listOf("CLASS", "TEACHER", "ROOM")


/**
 * Port of `TimetableView` + `WeekTimetablePage`'s state/data logic (TimetableView.swift). The
 * week-page cache + preload-radius pattern is reproduced with a plain in-memory map here since
 * [UntisClient] (unlike its iOS counterpart) has no built-in per-session timetable cache.
 */
@HiltViewModel
class TimetableViewModel @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val backendClient: BackendClient,
    private val viaBackend: dev.plattnericus.pokyh.data.backend.UntisViaBackend,
    private val widgetDataBridge: WidgetDataBridge,
    private val offlineStore: OfflineStore,
    private val schoolYears: dev.plattnericus.pokyh.data.untis.SchoolYears,
) : ViewModel() {

    /** The Digitales Register shows a pupil their own timetable only: no other timetables. */
    val otherTimetables: Boolean get() = appState.session.value?.isRegister != true

    private val _ui = MutableStateFlow(TimetableUiState())
    val ui: StateFlow<TimetableUiState> = _ui.asStateFlow()

    /** Monday of the CURRENT calendar week (ISO-8601, Monday-first) — every [weekOffset] is
     * relative to this, exactly like iOS's `thisMonday`. */
    // The school week: from Saturday 17:00 the coming one, as on the web.
    private var thisMonday: LocalDate = appState.day.value.week

    // ── Other timetables ("Weitere Stundenpläne") ───────────────────────────

    private val _source = MutableStateFlow<dev.plattnericus.pokyh.data.model.TimetableSource?>(null)

    /** The class (teacher, room) shown instead of the own timetable; null: the own one. */
    val source: StateFlow<dev.plattnericus.pokyh.data.model.TimetableSource?> = _source.asStateFlow()

    /** Per kind: the list, or null while it loads; a kind in [filtersFailed] couldn't be read. */
    private val _filters = MutableStateFlow<Map<String, List<dev.plattnericus.pokyh.data.model.TimetableResource>>>(emptyMap())
    val filters: StateFlow<Map<String, List<dev.plattnericus.pokyh.data.model.TimetableResource>>> = _filters.asStateFlow()
    private val _filtersFailed = MutableStateFlow<Set<String>>(emptySet())
    val filtersFailed: StateFlow<Set<String>> = _filtersFailed.asStateFlow()

    // What was read ahead ([WeekAhead]) is there from the first frame on.
    private val _pages = MutableStateFlow<Map<Int, WeekPageState>>((-2..2).mapNotNull { o -> atHand(o)?.let { o to it } }.toMap())
    val pages: StateFlow<Map<Int, WeekPageState>> = _pages.calmly().stateIn(viewModelScope, SharingStarted.Eagerly, _pages.value)

    /** A week that is in memory already. */
    private fun atHand(offset: Int): WeekPageState.Data? {
        val session = appState.session.value?.takeIf { it.hasUntis } ?: return null
        return offlineStore.now<List<TimetableEntry>>(weekCacheKey(session.studentId, offset))?.let { WeekPageState.Data(it.value, it.savedAt) }
    }

    /**
     * This student's Abwesenheiten per school year, for the Vorentschuldigung / Entschuldigt /
     * Unentschuldigt overlay. Loaded here on its own — the Abwesenheiten tab never has to be opened
     * first — and shares that tab's offline key, so either screen refreshes the other's copy.
     */
    private val _absences = MutableStateFlow(
        appState.session.value?.let { s ->
            val year = SchoolDates.currentSchoolYear
            offlineStore.now<List<AbsenceEntry>>(absencesKey(s.studentId, year))?.let { mapOf(year to it.value) }
        }.orEmpty(),
    )
    val absences: StateFlow<Map<Int, List<AbsenceEntry>>> = _absences.calmly().stateIn(viewModelScope, SharingStarted.Eagerly, _absences.value)

    private val _detail = MutableStateFlow<MergedSlot?>(null)
    val detail: StateFlow<MergedSlot?> = _detail.asStateFlow()

    init {
        selectInitialDay()
        ensureWeek(0)
        prefetchAdjacent(0)
        viewModelScope.launch { schoolYears.load() }
        viewModelScope.launch {
            var known = appState.day.value
            appState.day.collect { day ->
                val before = known
                known = day
                if (day != before) dayBegins(before, day)
            }
        }
        // The school's breaks by name, kept on the device for offline weeks.
        viewModelScope.launch {
            val s = appState.session.value?.takeIf { it.hasUntis } ?: return@launch
            offlineStore.schoolHolidays(s, untisClient, anew = true)
        }
        loadWeekAbsences(0)
        loadAbsences(SchoolDates.currentSchoolYear)
        viewModelScope.launch {
            appState.connected.collect {
                _pages.value.forEach { (offset, page) -> ensureWeek(offset, force = page is WeekPageState.Error) }
                loadWeekAbsences(_ui.value.weekOffset)
                loadAbsences(schoolYearOf(_ui.value.weekOffset))
            }
        }
        // "Im Stundenplan ansehen" from the Abwesenheiten screen: go to that date's week and day.
        viewModelScope.launch {
            appState.timetableJump.collect { dateNum ->
                if (dateNum != null) {
                    val lesson = appState.takeJumpLesson()
                    appState.consumeTimetableJump()
                    goToDate(dateNum)
                    if (lesson != null) openWhenLoaded(dateNum, lesson)
                }
            }
        }
        // Coming back to the app re-reads them, so an absence excused in the meantime shows as
        // "Entschuldigt" instead of "Unentschuldigt".
        viewModelScope.launch {
            var seen = appState.resumeSignal.value
            appState.resumeSignal.collect { signal ->
                if (signal != seen) {
                    seen = signal
                    loadAbsences(schoolYearOf(_ui.value.weekOffset))
                }
            }
        }
        // `timetableHomeSignal` is bumped on every Timetable-tab (re-)selection (AppState.selectTab)
        // — jump back to "today", mirroring `.onChange(of: app.timetableHomeSignal)`.
        viewModelScope.launch {
            var seen = appState.timetableHomeSignal.value
            appState.timetableHomeSignal.collect { signal ->
                if (signal != seen) {
                    seen = signal
                    goToday()
                    // Back on the tab, e.g. after excusing an absence in the Abwesenheiten screen.
                    loadAbsences(SchoolDates.currentSchoolYear)
                }
            }
        }
    }

    // ── Date helpers ─────────────────────────────────────────────────────────

    fun mondayOf(offset: Int): LocalDate = thisMonday.plus(DatePeriod(days = offset * 7))
    fun dateOf(offset: Int, dayIndex: Int): LocalDate = mondayOf(offset).plus(DatePeriod(days = dayIndex))
    fun dateNumOf(date: LocalDate): Int = date.year * 10000 + date.month.number * 100 + date.day
    fun dateNumOf(offset: Int, dayIndex: Int): Int = dateNumOf(dateOf(offset, dayIndex))
    fun todayDateNum(): Int = dateNumOf(Clock.System.todayIn(TimeZone.currentSystemDefault()))

    fun weekNumber(offset: Int): Int = isoWeekNumber(mondayOf(offset))

    private fun isoWeekNumber(date: LocalDate): Int {
        val dow = date.dayOfWeek.isoDayNumber
        val thursday = date.plus(DatePeriod(days = 4 - dow))
        val yearStart = LocalDate(thursday.year, 1, 1)
        val dayOfYear = thursday.toEpochDays() - yearStart.toEpochDays() + 1
        return ((dayOfYear - 1) / 7 + 1).toInt()
    }

    /** The school year (starting 1 September) the week at [offset] belongs to — Thursday decides,
     * like the ISO week number, so a week straddling 1 September counts toward the new year. */
    fun schoolYearOf(offset: Int): Int {
        val thursday = dateOf(offset, 3)
        return if (thursday.month.number >= 9) thursday.year else thursday.year - 1
    }

    /** The school years to pick, newest first ([dev.plattnericus.pokyh.data.untis.SchoolYears]). */
    val availableSchoolYears: StateFlow<List<Int>> = schoolYears.years(_ui.map { schoolYearOf(it.weekOffset) })
        .stateIn(viewModelScope, SharingStarted.Eagerly, schoolYears.first(SchoolDates.currentSchoolYear))

    /**
     * Year picker, as on the web: the current school year goes back to today, any other one to the
     * same week of the school year shifted into that year.
     */
    fun selectSchoolYear(year: Int) {
        val shownYear = schoolYearOf(_ui.value.weekOffset)
        if (year == shownYear) return
        if (year == SchoolDates.currentSchoolYear) {
            goToday()
            return
        }
        val shown = mondayOf(_ui.value.weekOffset)
        val y = shown.year + (year - shownYear)
        val target = runCatching { LocalDate(y, shown.month.number, shown.day) }.getOrElse { LocalDate(y, shown.month.number, 28) }
        val offset = ((mondayOfWeek(target).toEpochDays() - thisMonday.toEpochDays()) / 7).toInt()
        setWeekOffset(offset.coerceIn(-TIMETABLE_PAGE_SPAN, TIMETABLE_PAGE_SPAN))
    }

    /** Shows the week containing [dateNum] (yyyyMMdd) with that weekday selected for day mode. */
    fun goToDate(dateNum: Int) {
        val date = runCatching { LocalDate(dateNum / 10000, (dateNum / 100) % 100, dateNum % 100) }.getOrNull() ?: return
        val offset = ((mondayOfWeek(date).toEpochDays() - thisMonday.toEpochDays()) / 7).toInt()
            .coerceIn(-TIMETABLE_PAGE_SPAN, TIMETABLE_PAGE_SPAN)
        _ui.update { it.copy(selectedDay = (date.dayOfWeek.isoDayNumber - 1).coerceIn(0, 5)) }
        setWeekOffset(offset)
    }

    /** The week as a title: "23. – 28. Nov.", over two months "30. Nov. – 5. Dez.". */
    fun rangeTitle(offset: Int): String {
        val start = mondayOf(offset)
        val end = dateOf(offset, 5)
        val i18n = dev.plattnericus.pokyh.core.i18n.I18n
        val c = i18n.s.common
        val from = when {
            start.month != end.month -> c.dayMonthShort(start.day, start.month.number)
            i18n.lang.value == dev.plattnericus.pokyh.core.i18n.Lang.De -> "${start.day}."
            else -> "${start.day}"
        }
        return "$from – ${c.dayMonthShort(end.day, end.month.number)}"
    }

    private fun selectInitialDay() {
        val todayNum = todayDateNum()
        val idx = (0..5).firstOrNull { dateNumOf(0, it) == todayNum } ?: 0
        _ui.update { it.copy(selectedDay = idx) }
    }

    // ── Week paging / cache ──────────────────────────────────────────────────

    /** Called when a pager page becomes the current page — loads it (spinner only if not
     * cached yet) and refreshes the header's [TimetableUiState.weekOffset]. */
    fun onWeekPageVisible(offset: Int) {
        _ui.update { it.copy(weekOffset = offset) }
        val year = schoolYearOf(offset)
        loadWeekAbsences(offset)
        if (year !in _absences.value) loadAbsences(year)
        ensureWeek(offset)
        prefetchAdjacent(offset)
    }

    private fun ensureWeek(offset: Int, force: Boolean = false) {
        val cached = _pages.value[offset]
        if (cached is WeekPageState.Data && !force) {
            // Already have data → revalidate silently in the background (no spinner flash).
            viewModelScope.launch { fetchWeek(offset, silent = true) }
            return
        }
        _pages.update { it + (offset to (atHand(offset) ?: WeekPageState.Loading)) }
        viewModelScope.launch { fetchWeek(offset, silent = false) }
    }

    /** Preload radius 2 around [center] → a 5-week window is always cached, matching iOS's
     * `preloadRadius`/`prefetchAdjacent`. Only fetches weeks not already cached. */
    private fun prefetchAdjacent(center: Int) {
        for (d in -2..2) {
            if (d == 0) continue
            val off = center + d
            if (off < -TIMETABLE_PAGE_SPAN || off > TIMETABLE_PAGE_SPAN) continue
            if (_pages.value[off] == null) {
                _pages.update { it + (off to (atHand(off) ?: WeekPageState.Loading)) }
                viewModelScope.launch { fetchWeek(off, silent = false) }
            }
        }
    }

    /** `tt-<studentId>-<monday>` — one file per week per account, so switching accounts or
     * paging back never serves someone else's week. Another timetable has its own. */
    private fun weekCacheKey(studentId: Int, offset: Int) = _source.value?.let { "tt-${it.type}${it.id}-${mondayOf(offset)}" }
        ?: weekKey(studentId, mondayOf(offset))


    /** Every kind at once: which of them the school shows at all decides what there is to choose. */
    fun loadFilters() = OTHER_KINDS.forEach { loadFilters(it) }

    fun loadFilters(type: String, force: Boolean = false) {
        if (!force && (type in _filters.value)) return
        val session = appState.session.value ?: return
        _filtersFailed.update { it - type }
        val key = "others-${session.studentId}-$type"
        val serializer = ListSerializer(dev.plattnericus.pokyh.data.model.TimetableResource.serializer())
        viewModelScope.launch {
            // Last time's list at once; the new one replaces it when it lands.
            runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.let { kept -> _filters.update { it + (type to kept.value) } }
            runCatching { offlineStore.load(key, serializer) { untisClient.timetableFilters(session, type) } }
                .onSuccess { list -> _filters.update { it + (type to list.value) } }
                .onFailure { _filtersFailed.update { it + type } }
        }
    }

    /** Shows another timetable (or, with null, the own one again) from the same week on. */
    fun chooseSource(next: dev.plattnericus.pokyh.data.model.TimetableSource?) {
        if (next == _source.value) return
        _source.value = next
        _pages.value = emptyMap()
        val offset = _ui.value.weekOffset
        ensureWeek(offset)
        prefetchAdjacent(offset)
    }

    private suspend fun fetchWeek(offset: Int, silent: Boolean) {
        val session = appState.session.value ?: return
        if (!session.hasUntis) {
            _pages.update { it + (offset to WeekPageState.Data(emptyList())) }
            return
        }
        val key = weekCacheKey(session.studentId, offset)
        // The stored week on screen straight away; the fresh one replaces it when it lands.
        if (!silent) {
            runCatching { offlineStore.peek(key, ListSerializer(TimetableEntry.serializer())) }.getOrNull()?.let { stored ->
                if (_pages.value[offset] !is WeekPageState.Data) {
                    _pages.update { it + (offset to WeekPageState.Data(stored.value, stored.savedAt, stale = false)) }
                }
            }
        }
        try {
            val shownSource = _source.value
            val result = offlineStore.load(key, ListSerializer(TimetableEntry.serializer())) {
                untisClient.timetable(session, session.studentId, mondayOf(offset).toString(), shownSource)
            }
            // An answer for a timetable no longer shown is dropped.
            if (shownSource != _source.value) return
            val entries = result.value
            _pages.update { it + (offset to WeekPageState.Data(entries, result.savedAt, result.stale)) }
            // Only a live answer is worth telling the widget about: republishing a restored week
            // would overwrite a fresher snapshot with an older one just because this screen
            // happened to open offline.
            if (!result.stale && shownSource == null) {
                // The current week keeps the widgets fresh.
                if (offset == 0) widgetDataBridge.publishTimetable(entries, session.username)
            }
        } catch (e: Exception) {
            if (e is AppError && e.isSessionExpired) {
                appState.handleSessionExpired()
                // Locked at once if it is so; otherwise the week can be asked for again.
                if (_pages.value[offset] !is WeekPageState.Data) {
                    _pages.update { it + (offset to WeekPageState.Error(dev.plattnericus.pokyh.core.i18n.I18n.s.common.sessionExpired)) }
                }
                return
            }
            if (!silent) {
                val message = (e as? AppError)?.message ?: e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
                _pages.update { it + (offset to WeekPageState.Error(message)) }
            }
        }
    }

    fun retryWeek(offset: Int) {
        viewModelScope.launch {
            appState.reconnect()
            ensureWeek(offset, force = true)
        }
    }

    val pull = Pull(viewModelScope, appState) {
        val offset = _ui.value.weekOffset
        loadWeekAbsences(offset)
        loadAbsences(schoolYearOf(offset))
        // Whoever stands before an error sees it go away or stay; a week on screen stays there meanwhile.
        fetchWeek(offset, silent = true)
    }

    /**
     * The Abwesenheiten of one week, straight from WebUntis.
     *
     * A school year walks 100 entries per page and takes noticeably longer than the week of
     * timetable it is drawn over, so the visible week is fetched on its own: one page, landing with
     * the lessons. [loadAbsences] then fills in the rest of the year behind it.
     */
    private fun loadWeekAbsences(offset: Int) {
        val session = appState.session.value ?: return
        if (!session.hasUntis) return
        val year = schoolYearOf(offset)
        viewModelScope.launch {
            val monday = mondayOf(offset)
            val saturday = monday.plus(DatePeriod(days = 5))
            val list = runCatching {
                untisClient.absences(session, session.studentId, dateNumOf(monday).toString(), dateNumOf(saturday).toString())
            }.getOrNull() ?: return@launch
            _absences.update { current ->
                val merged = LinkedHashMap<Int, AbsenceEntry>()
                current[year].orEmpty().forEach { merged[it.id] = it }
                list.forEach { merged[it.id] = it }
                current + (year to merged.values.toList())
            }
        }
    }

    private fun loadAbsences(year: Int) {
        val session = appState.session.value ?: return
        if (!session.hasUntis) return
        val key = absencesKey(session.studentId, year)
        viewModelScope.launch {
            // The stored copy first: the Abwesenheiten request walks a whole school year page by
            // page, so waiting for it would leave the grid without its overlay for a second or two
            // every time. It is replaced by the fresh answer below as soon as that lands.
            if (year !in _absences.value) {
                runCatching { offlineStore.peek(key, ListSerializer(AbsenceEntry.serializer())) }
                    .getOrNull()
                    ?.let { cached -> _absences.update { it + (year to cached.value) } }
            }
            try {
                val list = offlineStore.load(
                    key = key,
                    serializer = ListSerializer(AbsenceEntry.serializer()),
                ) {
                    untisClient.absences(
                        session,
                        session.studentId,
                        SchoolDates.yearStart(year).toString(),
                        SchoolDates.yearEnd(year).toString(),
                    )
                }.value
                _absences.update { it + (year to list) }
            } catch (_: Exception) {
                // No overlay rather than a wrong one; the timetable itself reports a session expiry.
            }
        }
    }

    // ── Mode / navigation ────────────────────────────────────────────────────

    fun setMode(mode: TimetableMode) = _ui.update { it.copy(mode = mode) }

    /**
     * The app was left open into another day. The loaded weeks keep their dates, counted from the new
     * week; whoever looked at today sees the new one, everybody else stays where they are.
     */
    private fun dayBegins(before: SchoolDay, day: SchoolDay) {
        val at = _ui.value
        val wasToday = at.weekOffset == 0 && dateOf(0, at.selectedDay) == before.date
        val weeks = ((day.week.toEpochDays() - thisMonday.toEpochDays()) / 7).toInt()
        if (weeks != 0) {
            thisMonday = day.week
            _pages.update { pages -> pages.mapKeys { (offset, _) -> offset - weeks } }
        }
        when {
            wasToday || (weeks != 0 && at.weekOffset == 0) -> goToday()
            weeks != 0 -> setWeekOffset((at.weekOffset - weeks).coerceIn(-TIMETABLE_PAGE_SPAN, TIMETABLE_PAGE_SPAN))
        }
    }

    fun goToday() {
        _ui.update { it.copy(weekOffset = 0) }
        selectInitialDay()
        ensureWeek(0)
        prefetchAdjacent(0)
    }

    /** Week-mode chevrons — used directly by the header when the pager itself owns the swipe. */
    fun setWeekOffset(offset: Int) {
        _ui.update { it.copy(weekOffset = offset) }
        ensureWeek(offset)
        prefetchAdjacent(offset)
    }

    // ── Detail sheet ─────────────────────────────────────────────────────────

    /** Opens a lesson's detail once its week is in (the exam from Home's card). */
    private fun openWhenLoaded(dateNum: Int, lessonId: Int) {
        val offset = _ui.value.weekOffset
        viewModelScope.launch {
            val page = kotlinx.coroutines.withTimeoutOrNull(15_000) {
                _pages.first { it[offset] is WeekPageState.Data }[offset] as WeekPageState.Data
            } ?: return@launch
            val slot = dev.plattnericus.pokyh.data.untis.TimetableSlots.buildSlots(page.entries.filter { it.date == dateNum })
                .firstOrNull { s -> s.display.id == lessonId || s.replacement?.id == lessonId || s.display.lessonId == lessonId }
                ?: return@launch
            showDetail(slot)
        }
    }

    private val _sentExcuses = MutableStateFlow<List<dev.plattnericus.pokyh.data.untis.UntisClient.SentExcuse>>(emptyList())

    /** The excuses sent to the class teachers, read once a lesson's detail is opened. */
    val sentExcuses: StateFlow<List<dev.plattnericus.pokyh.data.untis.UntisClient.SentExcuse>> = _sentExcuses.asStateFlow()
    private var excusesRead = false

    fun showDetail(slot: MergedSlot) {
        if (!excusesRead) {
            excusesRead = true
            appState.session.value?.takeIf { it.hasUntis }?.let { s ->
                viewModelScope.launch {
                    runCatching {
                        appState.backendOrDevice({ token -> viaBackend.sentExcuses(s, token) }) { untisClient.sentExcuses(s) }
                    }.onSuccess { _sentExcuses.value = it }.onFailure { excusesRead = false } }
            }
        }
        _detail.value = slot
        loadLessonDetail(slot.display)
    }

    fun dismissDetail() {
        _detail.value = null
        lessonDetailJob?.cancel()
    }

    /** The open lesson's detail from WebUntis (classes, group, lesson texts, homework). */
    data class LessonDetailState(val loading: Boolean = false, val detail: LessonDetail? = null)

    private val _lessonDetail = MutableStateFlow(LessonDetailState())
    val lessonDetail: StateFlow<LessonDetailState> = _lessonDetail.asStateFlow()

    /** Kept while the screen lives, so a lesson opened again shows everything at once. */
    private val lessonDetails = mutableMapOf<String, LessonDetail>()
    private var lessonDetailJob: kotlinx.coroutines.Job? = null

    private fun loadLessonDetail(entry: TimetableEntry) {
        lessonDetailJob?.cancel()
        val session = appState.session.value
        // Cancelled lessons have nothing worth waiting for; offline there is no detail at all.
        if (entry.isCancelled || session == null || appState.isOffline.value) {
            _lessonDetail.value = LessonDetailState()
            return
        }
        val key = "${session.username}-${entry.id}-${entry.lessonId}-${entry.date}-${entry.startTime}-${entry.endTime}"
        lessonDetails[key]?.let {
            _lessonDetail.value = LessonDetailState(detail = it)
            return
        }
        _lessonDetail.value = LessonDetailState(loading = true)
        lessonDetailJob = viewModelScope.launch {
            // A failed detail only means the popup shows what the timetable knows.
            val detail = runCatching { untisClient.lessonDetail(session, entry) }.getOrNull()
            if (!isActive) return@launch
            if (detail != null) lessonDetails[key] = detail
            _lessonDetail.value = LessonDetailState(detail = detail)
        }
    }

    // ── .ics export ──────────────────────────────────────────────────────────

    /** "Diese Woche exportieren" — exports the week currently shown in the header. */
    fun exportWeek(context: Context) {
        // Not there (still loading, or no answer) isn't the same as a week without lessons.
        val week = _pages.value[_ui.value.weekOffset] as? WeekPageState.Data ?: return Feedback.failed { it.notExported }
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.timetable
        share(context, week.entries, t.icsWeekFile, t.icsWeekName) { it.weekWithoutLessons }
    }

    private fun share(context: Context, entries: List<TimetableEntry>, file: String, name: String, ifEmpty: (FeedbackStrings) -> String) {
        if (entries.isEmpty()) return Feedback.info(text = ifEmpty)
        runCatching { shareIcs(context, file, buildIcs(entries, name)) }.onFailure { Feedback.failed { it.notExported } }
    }

    /** "Prüfungen exportieren" — [UntisClient] has no dedicated `upcomingExams` endpoint (unlike
     * iOS's `UntisClient.shared.upcomingExams`), so this scans the next [EXAM_LOOKAHEAD_WEEKS]
     * weeks' timetables (reusing the cache where possible) and collects exam entries from today on. */
    fun exportExams(context: Context) {
        val session = appState.session.value ?: return
        viewModelScope.launch {
            _ui.update { it.copy(exporting = true) }
            val todayNum = todayDateNum()
            val exams = mutableListOf<TimetableEntry>()
            var missing: Throwable? = null
            for (w in 0..EXAM_LOOKAHEAD_WEEKS) {
                val cached = _pages.value[w] as? WeekPageState.Data
                val weekEntries = cached?.entries
                    ?: runCatching { untisClient.timetable(session, session.studentId, mondayOf(w).toString()) }.onFailure { missing = it }.getOrNull()
                    ?: emptyList()
                exams += weekEntries.filter { it.isExam && it.date >= todayNum }
            }
            _ui.update { it.copy(exporting = false) }
            val t = dev.plattnericus.pokyh.core.i18n.I18n.s.timetable
            // "No exams" only where every week was read.
            val reason = missing
            if (exams.isEmpty() && reason != null) return@launch Feedback.failed(reason) { it.notExported }
            share(context, exams, t.icsExamsFile, t.icsExamsName) { it.noExamsAhead }
        }
    }

    private companion object {
        const val EXAM_LOOKAHEAD_WEEKS = 12
    }
}

// ── Minimal .ics builder (VCALENDAR/VEVENT per lesson) ──────────────────────

private fun icsDateTime(dateYyyyMMdd: Int, timeHHmm: Int): String {
    val y = dateYyyyMMdd / 10000
    val m = (dateYyyyMMdd / 100) % 100
    val d = dateYyyyMMdd % 100
    val h = timeHHmm / 100
    val mi = timeHHmm % 100
    return "%04d%02d%02dT%02d%02d00".format(y, m, d, h, mi)
}

private fun icsEscape(s: String): String =
    s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")

private fun buildIcs(entries: List<TimetableEntry>, calendarName: String): String {
    val sb = StringBuilder()
    sb.append("BEGIN:VCALENDAR\r\n")
    sb.append("VERSION:2.0\r\n")
    sb.append("PRODID:-//POKYH//Android//DE\r\n")
    sb.append("CALSCALE:GREGORIAN\r\n")
    sb.append("X-WR-CALNAME:${icsEscape(calendarName)}\r\n")
    for (e in entries.sortedWith(compareBy({ it.date }, { it.startTime }))) {
        val summary = e.subjectName.ifEmpty { e.note ?: dev.plattnericus.pokyh.core.i18n.I18n.s.timetable.lesson }
        sb.append("BEGIN:VEVENT\r\n")
        sb.append("UID:${e.id}-${e.date}-${e.startTime}@${dev.plattnericus.pokyh.data.network.Config.Site.host}\r\n")
        sb.append("DTSTART:${icsDateTime(e.date, e.startTime)}\r\n")
        sb.append("DTEND:${icsDateTime(e.date, e.endTime)}\r\n")
        sb.append("SUMMARY:${icsEscape(summary)}\r\n")
        if (e.roomName.isNotEmpty()) sb.append("LOCATION:${icsEscape(e.roomName)}\r\n")
        val descParts = listOfNotNull(
            e.teacherName.takeIf { it.isNotEmpty() }?.let { "${dev.plattnericus.pokyh.core.i18n.I18n.s.timetable.icsTeacher}: $it" },
            e.examDescription?.takeIf { it.isNotEmpty() },
            e.note?.takeIf { it.isNotEmpty() },
        )
        if (descParts.isNotEmpty()) sb.append("DESCRIPTION:${icsEscape(descParts.joinToString("\n"))}\r\n")
        sb.append("END:VEVENT\r\n")
    }
    sb.append("END:VCALENDAR\r\n")
    return sb.toString()
}
