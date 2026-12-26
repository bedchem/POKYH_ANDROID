package dev.plattnericus.pokyh.core.recap

import dev.plattnericus.pokyh.core.calm.Work
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject

/**
 * Recaps in the app — the web's `lib/recap.ts`, `lib/recap-data.ts` and `RecapHost`: the
 * recaps the account may open now (pokyh-backend `/recaps`), which one is on screen, and the
 * WebUntis figures of a recap's period, worked out on this device and sent nowhere.
 *
 * A recap no device of the account has shown yet is announced after signing in, once: to be watched
 * now, or later from the profile. Whether it was shown — and watched to the end — is kept on the
 * POKYH server (`POST /recaps/:id/view`), so one opened on the web is not announced here.
 */
@Singleton
class RecapStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val untisClient: UntisClient,
) {
    data class State(
        /** null until the first answer. */
        val recaps: List<BackendClient.Recap>? = null,
        /** The recap on screen. */
        val open: String? = null,
        /** The recap waiting to be announced: once, on the phone's next quiet moment (RecapInvite). */
        val invite: String? = null,
    )

    data class Progress(val done: Int, val total: Int)

    // An error in work started here (the school type, the figures) is logged, not the end of the app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + dev.plattnericus.pokyh.core.diagnostics.CrashLog.background)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var started = false
    private var refresher: Job? = null
    private val running = HashMap<String, Deferred<RecapFigures.Untis>>()
    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = _progress.asStateFlow()

    private val zone = ZoneId.of("Europe/Rome")

    companion object {
        /** The parts the school type rests on. */
        private val TYPE_SECTIONS = setOf("school", "absences", "grades")
        /** How often the school type is worked out at most. */
        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        private const val WEEKS = "pokyh_recapweeks"

        /** Per school and student: two accounts at different schools can share a student id. */
        private fun weeksKey(session: UserSession) = "${session.schoolRef.server}/${session.schoolRef.loginName}:${session.studentId}"

        /** Removes the weeks kept for an account that leaves this phone. */
        fun forget(context: Context, session: UserSession) {
            context.getSharedPreferences(WEEKS, Context.MODE_PRIVATE).edit().remove(weeksKey(session)).apply()
        }
    }

    /** Follows the signed-in account: its recaps, every 15 minutes again. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            var who: String? = null
            // Again once the sign-in brings the token: without it nothing could be read.
            appState.session.distinctUntilChangedBy { it?.username to (it?.apiToken != null) }.collect { s ->
                refresher?.cancel()
                if (s?.username != who) _state.value = State()
                who = s?.username
                if (s == null) return@collect
                checkSchoolType()
                refresher = scope.launch {
                    while (true) {
                        refresh()
                        maybeInvite()
                        delay(15 * 60_000L)
                    }
                }
            }
        }
    }

    /** The account's recaps; an error leaves the last answer (or none) in place. */
    suspend fun refresh(): List<BackendClient.Recap> {
        val list = runCatching { appState.withFreshApiToken { backendClient.recaps(it) } }.getOrNull()
        if (list != null) _state.update { it.copy(recaps = list) }
        return _state.value.recaps.orEmpty()
    }

    /** Watched on no device, and not announced to the account on this phone. */
    private fun unannounced() = _state.value.recaps.orEmpty().filter { it.openedAt == null && !invitedPrefs.getBoolean(inviteKey(it.id), false) }

    // Announced once nothing has moved for a moment (the web's SETTLE_MS, then quiet).
    private suspend fun maybeInvite() {
        val due = unannounced().firstOrNull() ?: return
        if (_state.value.open != null || _state.value.invite != null) return
        // Not over a crash report: tried again at the next refresh.
        if (dev.plattnericus.pokyh.core.diagnostics.CrashLog.waiting.value) return
        delay(2200)
        if (appState.phase.value != AppState.Phase.Authed || appState.busy.value) return
        if (dev.plattnericus.pokyh.core.diagnostics.CrashLog.waiting.value) return
        _state.update { it.copy(invite = due.id) }
    }

    private fun inviteKey(id: String) = "${appState.session.value?.username.orEmpty().lowercase()}:$id"

    /** The announcement is on screen: with it all there are by now, one popup is enough for them. */
    fun announced() {
        val ids = unannounced().map { it.id }
        invitedPrefs.edit().apply { ids.forEach { putBoolean(inviteKey(it), true) } }.apply()
    }

    fun later() = _state.update { it.copy(invite = null) }

    private val invitedPrefs get() = context.getSharedPreferences("pokyh_recap_auto", Context.MODE_PRIVATE)

    fun open(id: String) = _state.update { it.copy(open = id, invite = null) }

    fun close() = _state.update { it.copy(open = null) }

    suspend fun detail(id: String): BackendClient.RecapDetail = appState.withFreshApiToken { backendClient.recap(id, it) }

    /** Opened (and, [finished], watched to the end), on every device of the account. */
    fun markView(id: String, finished: Boolean) {
        scope.launch {
            val view = runCatching { appState.withFreshApiToken { backendClient.markRecapView(id, finished, it) } }.getOrNull() ?: return@launch
            _state.update { s -> s.copy(recaps = s.recaps?.map { r -> if (r.id == id) r.copy(openedAt = view.openedAt, finishedAt = view.finishedAt) else r }) }
        }
    }

    // ── Where the story was left, and the school type ─────────────────────────

    /** Keeps where the story is and the guesses made: here at once, on the server in the background. */
    fun saveProgress(id: String, mark: BackendClient.RecapProgressMark) {
        val json = mark.sendable?.let { Json.parseToJsonElement(it.toJson()) } ?: return
        _state.update { s -> s.copy(recaps = s.recaps?.map { if (it.id == id) it.copy(progress = json) else it }) }
        scope.launch { runCatching { appState.withFreshApiToken { backendClient.saveRecapProgress(id, mark, it) } } }
    }

    /** How many use POKYH, for the story's thank-you page; null if it cannot be asked. */
    suspend fun totals(): BackendClient.PublicTotals? =
        runCatching { backendClient.publicTotals() }.getOrNull()?.takeIf { it.users > 0 && it.schools >= 0 }

    // ── The school type, counted by week (the website's lib/school-type.ts) ──────────────────────
    //
    // At most once a week, in the background, this device works the type out from WebUntis with the
    // student's own session, from the school year so far, as a recap's story would. It keeps the
    // type it sent and sends only when the type changed: only its name, with the one it sent
    // before, so the server moves the count over. Someone who does not come back keeps counting as
    // they last were; coming back after weeks, the check runs again on fresh figures.

    private val typePrefs get() = context.getSharedPreferences("pokyh_schooltype", Context.MODE_PRIVATE)
    /** Before the weekly counting: the type sent per recap ("<recap>_<account>"). */
    private val legacyTypePrefs get() = context.getSharedPreferences("pokyh_recaptype", Context.MODE_PRIVATE)

    /** How many had each school type in the week a recap's period ends; null if it cannot be asked. */
    suspend fun typeTotals(periodTo: String): BackendClient.RecapTypeTotals? =
        runCatching { appState.withFreshApiToken { backendClient.schoolTypeTotals(periodTo, it) } }.getOrNull()

    private var checking = false

    /** Works the school type out and sends it when it changed; at most once a week per account. */
    private fun checkSchoolType() {
        val session = appState.session.value ?: return
        if (!session.hasUntis || session.apiToken == null || checking) return
        val account = session.username
        val checkedKey = "checked_$account"
        if (System.currentTimeMillis() - typePrefs.getLong(checkedKey, 0L) < WEEK_MS) return
        checking = true
        scope.launch {
            try {
                delay(8000)
                if (appState.session.value?.username != account) return@launch
                val today = LocalDate.now(ZoneId.systemDefault())
                val from = LocalDate.of(if (today.monthValue >= 9) today.year else today.year - 1, 9, 1)
                val sections = TYPE_SECTIONS.toList()
                val recap = BackendClient.Recap("school-type", "", periodFrom = from.toString(), periodTo = today.toString(), sections = sections)
                val untis = runCatching { loadUntis(recap).await() }.getOrNull() ?: return@launch
                val input = RecapStoryModel.Input("", "", from.toString(), today.toString(), sections, untis, null)
                val status = RecapStoryModel.schoolStatus(input, precountFmt())
                if (status != null) {
                    val typeKey = "type_$account"
                    val sent = typePrefs.getString(typeKey, null)
                    // Sent when it changed, and once after the switch to weekly counting.
                    if (status.id.id != sent) {
                        val legacy = legacyTypePrefs.all.entries.firstOrNull { it.key.endsWith("_$account") }?.value as? String
                        runCatching { appState.withFreshApiToken { backendClient.sendSchoolType(status.id.id, sent ?: legacy, it) } }.getOrNull() ?: return@launch
                        typePrefs.edit().putString(typeKey, status.id.id).apply()
                        legacyTypePrefs.edit().apply { legacyTypePrefs.all.keys.filter { it.endsWith("_$account") }.forEach { remove(it) } }.apply()
                    }
                }
                typePrefs.edit().putLong(checkedKey, System.currentTimeMillis()).apply()
            } finally {
                checking = false
            }
        }
    }

    // Only the type is sent, never a figure: the formatting does not matter for it.
    private fun precountFmt() = object : RecapStoryModel.Fmt {
        override fun date(n: Int) = n.toString()
        override fun day(iso: String) = iso
        override fun weekday(i: Int) = i.toString()
        override fun time(minutes: Int) = minutes.toString()
        override fun num(n: Double, digits: Int) = "%.${digits}f".format(java.util.Locale.ROOT, n)
        override fun dish(name: BackendClient.RecapDishName) = name.de
    }

    // ── The WebUntis figures (lib/recap-data.ts) ───────────────────────────────

    /** The key of a recap's load in [progress], for the first page's button. */
    fun progressKey(recap: BackendClient.Recap, session: UserSession) =
        "${session.studentId}:${recap.periodFrom}:${recap.periodTo}:${recap.sections.joinToString(",")}"

    private val prefs get() = context.getSharedPreferences(WEEKS, Context.MODE_PRIVATE)

    private fun readWeeks(key: String): MutableMap<String, RecapFigures.Week> = runCatching {
        val o = JSONObject(prefs.getString(key, null) ?: return@runCatching LinkedHashMap())
        val out = LinkedHashMap<String, RecapFigures.Week>()
        for (monday in o.keys()) {
            val w = o.getJSONObject(monday)
            val days = HashMap<Int, List<RecapFigures.Lesson>>()
            val d = w.getJSONObject("days")
            for (day in d.keys()) {
                val arr = d.getJSONArray(day)
                days[day.toInt()] = (0 until arr.length()).map { i ->
                    val l = arr.getJSONArray(i)
                    RecapFigures.Lesson(l.getInt(0), l.getInt(1), l.getString(2), l.getString(3), l.getString(4), l.getInt(5))
                }
            }
            out[monday] = RecapFigures.Week(w.getLong("at"), days)
        }
        out
    }.getOrDefault(LinkedHashMap())

    private fun writeWeeks(key: String, weeks: Map<String, RecapFigures.Week>) {
        // A school year and a bit.
        val kept = weeks.keys.sorted().takeLast(60)
        val o = JSONObject()
        for (monday in kept) {
            val w = weeks.getValue(monday)
            val days = JSONObject()
            for ((day, lessons) in w.days) {
                days.put(day.toString(), JSONArray().apply {
                    lessons.forEach { put(JSONArray().put(it.start).put(it.end).put(it.subject).put(it.teachers).put(it.room).put(it.state)) }
                })
            }
            o.put(monday, JSONObject().put("at", w.at).put("days", days))
        }
        prefs.edit().putString(key, o.toString()).apply()
    }

    private fun isDue(week: RecapFigures.Week?, monday: String, now: Long): Boolean {
        if (week == null) return true
        val over = LocalDate.parse(monday).plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        // Loaded before the week was over: lessons may have changed since.
        val ttl = when {
            week.at < over -> 30L * 60_000
            now - over > 14L * 24 * 60 * 60_000 -> 30L * 24 * 60 * 60_000
            else -> 24L * 60 * 60_000
        }
        return now - week.at > ttl
    }

    private fun lessonsOf(entries: List<TimetableEntry>): Map<Int, List<RecapFigures.Lesson>> {
        val byDay = LinkedHashMap<Int, MutableList<RecapFigures.Lesson>>()
        for (e in entries) {
            val subject = e.subjectLong.ifEmpty { e.subjectName }
            if (subject.isEmpty()) continue
            val start = RecapFigures.toMinutes(e.startTime)
            val end = RecapFigures.toMinutes(e.endTime)
            if (end <= start) continue
            val state = when {
                e.isCancelled -> RecapFigures.CANCELLED
                e.isExam -> RecapFigures.EXAM
                e.isSubstitution -> RecapFigures.SUBSTITUTION
                else -> RecapFigures.LESSON
            }
            byDay.getOrPut(e.date) { ArrayList() }.add(RecapFigures.Lesson(start, end, subject, e.teacherLongName ?: e.teacherName, e.roomName, state))
        }
        return byDay.mapValues { it.value.sortedBy { l -> l.start } }
    }

    /**
     * The WebUntis figures of a recap's period, for the parts it shows; the banner's preload and
     * the story share one load. Parts WebUntis does not give this account come back as null.
     */
    fun loadUntis(recap: BackendClient.Recap): Deferred<RecapFigures.Untis> {
        val session = appState.session.value ?: throw AppError.sessionExpired
        val key = progressKey(recap, session)
        running[key]?.let { if (!it.isCancelled) return it }
        val job = scope.async(Work.waiting) { run(session, recap, key) }
        running[key] = job
        job.invokeOnCompletion { e -> if (e != null) running.remove(key) }
        return job
    }

    private suspend fun run(session: UserSession, recap: BackendClient.Recap, key: String): RecapFigures.Untis = coroutineScope {
        val sid = session.studentId
        val from = RecapFigures.numOfIso(recap.periodFrom)
        val to = RecapFigures.numOfIso(recap.periodTo)
        val now = LocalDateTime.now(zone)
        val until = minOf(to, RecapFigures.numOf(now.toLocalDate()))
        fun wants(s: String) = s in recap.sections
        val weeksKey = weeksKey(session)
        val stored = withContext(Work.waiting) { readWeeks(weeksKey) }
        val mondays = if (wants("school") || wants("absences")) RecapFigures.periodWeeks(from, to, now) else emptyList()
        val due = mondays.filter { isDue(stored[it], it, System.currentTimeMillis()) }
        val others = listOf(wants("absences"), wants("absences"), wants("grades"), wants("exams"), wants("classreg")).count { it }
        val total = due.size + others
        var done = 0
        fun step() {
            done += 1
            _progress.update { it + (key to Progress(done, total)) }
        }
        _progress.update { it + (key to Progress(0, total)) }

        var expired: AppError? = null
        suspend fun <T> settle(task: suspend () -> T): T? = try {
            task()
        } catch (e: AppError) {
            if (e.isSessionExpired) expired = e
            null
        } catch (_: Exception) {
            null
        } finally {
            step()
        }

        val years = setOf(SchoolDates.schoolYearOf(from), SchoolDates.schoolYearOf(until)).toList()
        fun yearArg(y: Int) = if (y == SchoolDates.currentSchoolYear) null else y

        val absences = async { if (wants("absences")) settle { untisClient.absences(session, sid, from.toString(), to.toString()) } else null }
        val times = async { if (wants("absences")) settle { untisClient.absenceTimes(session, sid, from.toString(), to.toString()) } else null }
        val grades = async { if (wants("grades")) settle { years.flatMap { untisClient.grades(session, sid, yearArg(it)) } } else null }
        val homework = async { if (wants("exams")) settle { untisClient.homeworks(session, from, to) } else null }
        val classreg = async { if (wants("classreg")) settle { years.flatMap { untisClient.classregEvents(session, sid, it) } } else null }

        // The weeks, a few at a time; a failed one once more at the end.
        val queue = ArrayDeque(due)
        val failed = ArrayList<String>()
        suspend fun loadWeek(monday: String, retry: Boolean) {
            try {
                val entries = untisClient.timetable(session, sid, monday)
                synchronized(stored) { stored[monday] = RecapFigures.Week(System.currentTimeMillis(), lessonsOf(entries)) }
            } catch (e: AppError) {
                if (e.isSessionExpired) expired = e else if (!retry) synchronized(failed) { failed.add(monday) }
            } catch (_: Exception) {
                if (!retry) synchronized(failed) { failed.add(monday) }
            }
        }
        (0 until minOf(3, due.size)).map {
            async {
                while (expired == null) {
                    val monday = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                    loadWeek(monday, retry = false)
                    step()
                }
            }
        }.awaitAll()
        for (monday in failed.toList()) {
            if (expired != null) break
            loadWeek(monday, retry = true)
        }
        if (due.isNotEmpty()) withContext(Work.waiting) { writeWeeks(weeksKey, stored) }
        val absencesList = absences.await()
        val timesList = times.await()
        val gradesList = grades.await()
        val homeworkList = homework.await()
        val classregList = classreg.await()
        expired?.let { throw it }

        RecapFigures.untis(
            RecapFigures.Sources(
                from = from,
                to = to,
                now = now,
                weeks = mondays.mapNotNull { m -> stored[m]?.let { m to it } }.toMap(),
                absences = absencesList?.map { RecapFigures.AbsenceIn(it.id, it.startDate, it.endDate, it.startTime, it.endTime, it.isExcused, it.hours, it.subjectName) },
                times = timesList?.map { RecapFigures.TimeIn(it.absenceId, it.minutes, it.subject, it.excused, it.date) },
                grades = gradesList?.map { s -> RecapFigures.GradeSubjectIn(s.subjectName, s.grades.map { RecapFigures.GradeIn(it.date, it.markDisplayValue, it.weight) }) },
                homework = homeworkList?.map { it.id to it.dueDate },
                classreg = classregList?.map { RecapFigures.ClassregIn(it.createDate, it.categoryName, it.eventReasonName) },
            ),
        )
    }
}
