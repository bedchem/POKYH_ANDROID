package dev.plattnericus.pokyh.core.bell

import kotlinx.coroutines.withContext
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.calm.Calm
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.util.GradeEntryOrder
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.MessageFolder
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the bell shows ([BellFeed]), read from where the rest of the app reads it — the web's
 * `components/app/useBell.ts`: the stored grades first, then WebUntis; the inbox; the to-dos and
 * the class's reminders from the backend; the streak from the account's activity. Opening the
 * bell reads again what is old enough. What was seen, and what was cleared away, is remembered
 * per account on the device and with the account (pokyh-backend `/users/me/bell`), so every
 * device — web and app — shows the same. One store for the whole app: every tab's bell is this one.
 */
@Singleton
class BellStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val backendClient: BackendClient,
    private val offlineStore: OfflineStore,
) {
    data class StreakView(val days: Int, val longest: Int, val week: List<Pair<String, Boolean>>)

    data class State(
        val feed: BellFeed.Feed = BellFeed.Feed(emptyList(), emptyList()),
        val fresh: Set<String> = emptySet(),
        /** New since the bell was last opened; what it said last until everything is read and the account's marks are in. */
        val newCount: Int = 0,
        /** [newCount] is a number to go by; before, nothing is known of this account. */
        val counted: Boolean = false,
        val streak: StreakView? = null,
        /** Nothing has arrived yet. */
        val loading: Boolean = true,
        val now: Long = System.currentTimeMillis(),
    )

    // A failure in work started here is logged, never the end of the app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + dev.plattnericus.pokyh.core.diagnostics.CrashLog.background)
    private val prefs = context.getSharedPreferences("pokyh_bell", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Open to-dos and the reminders still to come, as the School tab counts them, and what is next of each. */
    data class Waiting(val todos: Int = 0, val reminders: Int = 0)

    private val _waiting = MutableStateFlow(Waiting())
    val waiting: StateFlow<Waiting> = _waiting.asStateFlow()

    private var owner = ""
    private var input = BellFeed.Input()
    private var seen = BellFeed.SeenState()
    private var synced = false
    private val asked = HashMap<BellFeed.Source, Long>()
    /** What is being read right now: until all of it is in, the bell would count up number by number. */
    private val reading = HashSet<BellFeed.Source>()
    /** The number on this phone for the next start; -1 while there is none. */
    private var kept = -1
    private val again = mapOf(
        BellFeed.Source.Todos to 30_000L, BellFeed.Source.Reminders to 30_000L,
        BellFeed.Source.Grades to 60_000L, BellFeed.Source.Messages to 60_000L, BellFeed.Source.Streak to 600_000L,
    )

    // The account's copy of the marks: what it is known to hold, when it was last read.
    private val remoteSeen = HashSet<String>()
    private val remoteCleared = HashSet<String>()
    private var remoteRead = false
    private var pulledAt = 0L
    private var pushJob: Job? = null

    init {
        // The sign-in brought the token: to-dos, reminders and the streak can be read now.
        scope.launch {
            appState.session.map { it?.username to (it?.apiToken != null) }.distinctUntilChanged().drop(1)
                .collect { (_, hasToken) -> if (hasToken && owner.isNotEmpty()) start() }
        }
        // A server that gave no answer does again: what it did not say is asked once more.
        scope.launch { appState.serverBack.collect { if (owner.isNotEmpty()) start() } }
        // It did not come: what this phone knows is all there is.
        scope.launch {
            appState.isOffline.collect { offline -> if (offline) appState.session.value?.takeIf { owner.isNotEmpty() }?.let(::pull) }
        }
        // Someone was blocked or let in again: their reminders go or come back.
        scope.launch { appState.blockedPeople.drop(1).collect { if (owner.isNotEmpty()) recount() } }
        // The inbox changes when messages are read in the app (web: "pokyh-messages-updated").
        scope.launch {
            appState.readMessages.collect { ids ->
                patch(owner, { i -> i.copy(messages = i.messages?.map { m -> if (m.id in ids) m.copy(read = true) else m }) })
            }
        }
    }

    private var refreshedAt = 0L

    /** Times ("vor 5 Min.", "fällig in …") and what is due move with the clock. */
    fun tick() = publish()

    /** Back in the app after a while (5 minutes): everything again, as on the web. */
    fun resumed() {
        if (System.currentTimeMillis() - refreshedAt < 5 * 60_000L) return
        refresh()
    }

    /** Starts (or switches to) the signed-in account and reads what isn't read yet. */
    fun start() {
        val session = appState.session.value ?: return
        if (refreshedAt == 0L) refreshedAt = System.currentTimeMillis()
        val who = session.username.lowercase()
        if (who != owner) adopt(who)
        load(session, force = false)
        pull(session)
    }

    /** On opening the bell: everything old enough again, and the account's marks. */
    fun refresh() {
        val session = appState.session.value ?: return
        refreshedAt = System.currentTimeMillis()
        if (session.username.lowercase() != owner) adopt(session.username.lowercase())
        load(session, force = true)
        pull(session)
    }

    /** To-dos and reminders again, however recent: something was perhaps just ticked off or added. */
    fun recount() {
        val session = appState.session.value ?: return
        if (session.username.lowercase() != owner) return start()
        asked.remove(BellFeed.Source.Todos)
        asked.remove(BellFeed.Source.Reminders)
        load(session, force = false)
    }

    /** Everything shown counts as seen. */
    fun seeAll() {
        saveSeen(BellFeed.markSeen(BellFeed.settleSeen(seen, current().feed, loaded(), System.currentTimeMillis()), current().feed))
        // Also where it still stood there from last time.
        if (current().newCount == 0) return
        keepCount(0)
        _state.update { it.copy(newCount = 0) }
    }

    /** These items leave the feed for good, on every device of the account. */
    fun clear(keys: List<String>) {
        saveSeen(BellFeed.clearKeys(seen, keys))
    }

    private fun current() = _state.value

    private fun adopt(who: String) {
        owner = who
        input = BellFeed.Input()
        seen = readSeen(who)
        synced = false
        asked.clear()
        reading.clear()
        // What it said last, at once.
        kept = prefs.getInt("count_$who", -1)
        _state.update { it.copy(newCount = maxOf(0, kept), counted = kept >= 0) }
        remoteSeen.clear()
        remoteCleared.clear()
        remoteRead = false
        pulledAt = 0L
        publish()
    }

    private fun loaded(): List<BellFeed.Source> = buildList {
        if (input.grades != null) add(BellFeed.Source.Grades)
        if (input.messages != null) add(BellFeed.Source.Messages)
        if (input.reminders != null) add(BellFeed.Source.Reminders)
        if (input.todos != null) add(BellFeed.Source.Todos)
        if (input.streakRead) add(BellFeed.Source.Streak)
    }

    private fun due(source: BellFeed.Source, force: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val at = asked[source]
        if (at != null && !(force && now - at > (again[source] ?: 60_000L))) return false
        asked[source] = now
        return true
    }

    /** Reads [source] unless it was read just now. Nothing of an account that has since signed out counts. */
    private fun read(source: BellFeed.Source, force: Boolean, block: suspend () -> Unit) {
        if (!due(source, force)) return
        val who = owner
        reading += source
        scope.launch {
            block()
            if (who != owner) return@launch
            reading -= source
            publishSoon()
        }
    }

    private fun patch(who: String, change: (BellFeed.Input) -> BellFeed.Input, streak: StreakView? = null) {
        // An answer for an account that has since signed out is dropped.
        if (who != owner) return
        input = change(input)
        if (streak != null) _state.update { it.copy(streak = streak) }
        publishSoon()
    }

    private var soon: Job? = null

    /** What arrives together is shown together, sorted off the main thread, and never during a motion. */
    private fun publishSoon() {
        if (soon?.isActive == true) return
        soon = scope.launch {
            delay(80)
            Calm.await()
            while (true) {
                val from = input
                val now = System.currentTimeMillis()
                val built = withContext(Work.reading) { BellFeed.build(from, now) }
                if (from !== input) continue
                show(built, now)
                break
            }
        }
    }

    private fun load(session: UserSession, force: Boolean) {
        val who = owner
        if (session.hasUntis) {
            read(BellFeed.Source.Grades, force) {
                val key = "grades-${session.studentId}-${SchoolDates.currentSchoolYear}"
                val serializer = ListSerializer(SubjectGrades.serializer())
                // What the Noten tab stored counts at once; the fresh answer replaces it.
                runCatching { offlineStore.peek(key, serializer) }.getOrNull()?.let { patch(who, { i -> i.copy(grades = gradesFrom(it.value)) }) }
                runCatching { offlineStore.load(key, serializer) { untisClient.grades(session, session.studentId, null) } }
                    .onSuccess { r ->
                        GradeEntryOrder.observe(r.value)
                        patch(who, { i -> i.copy(grades = gradesFrom(r.value)) })
                    }
                    .onFailure { asked.remove(BellFeed.Source.Grades) }
            }
            read(BellFeed.Source.Messages, force) {
                runCatching { untisClient.messages(session, MessageFolder.Inbox) }
                    .onSuccess { list ->
                        patch(who, { i ->
                            i.copy(messages = list.map { m -> BellFeed.MessageIn(m.id, m.subject, m.senderName, BellFeed.parseTime(m.sentDate) ?: 0L, m.isRead) })
                        })
                    }
                    .onFailure {
                        asked.remove(BellFeed.Source.Messages)
                        if (session.apiToken == null) patch(who, { i -> i.copy(messages = i.messages ?: emptyList()) })
                    }
            }
        }
        val token = session.apiToken ?: return
        read(BellFeed.Source.Todos, force) {
            runCatching { backendClient.todos(session.username, token) }
                .onSuccess { list ->
                    patch(who, { i -> i.copy(todos = list.map { BellFeed.TodoIn(it.id, it.title, BellFeed.parseTime(it.dueAt), it.done) }) })
                }
                .onFailure { asked.remove(BellFeed.Source.Todos) }
        }
        val classId = session.classId
        if (classId != null) read(BellFeed.Source.Reminders, force) {
            runCatching { backendClient.reminders(classId, token) to appState.blockedPeople.first() }
                .onSuccess { (all, blocked) ->
                    val list = all.filter { it.createdBy !in blocked }
                    patch(who, { i ->
                        i.copy(reminders = list.map {
                            BellFeed.ReminderIn(
                                id = it.id,
                                title = it.title,
                                remindAt = BellFeed.parseTime(it.remindAt) ?: 0L,
                                createdAt = BellFeed.parseTime(it.createdAt) ?: 0L,
                                by = it.createdByUsername.ifEmpty { it.createdByName },
                                mine = (session.stableUid != null && it.createdBy == session.stableUid) || it.createdByUsername == session.username,
                            )
                        })
                    })
                }
                .onFailure { asked.remove(BellFeed.Source.Reminders) }
        }
        read(BellFeed.Source.Streak, force) {
            runCatching { backendClient.accountActivity(token) }
                .onSuccess { a ->
                    offlineStore.save(offlineStore.activityKey(session.username), a, dev.plattnericus.pokyh.data.model.ApiAccountActivity.serializer())
                    val today = BellFeed.parseTime(a.today) ?: BellFeed.startOfDay(System.currentTimeMillis())
                    val todayActive = a.days.lastOrNull()?.active ?: false
                    val active = a.days.filter { it.active }.mapNotNull { BellFeed.parseTime(it.date) }
                    val streak = BellFeed.StreakIn(
                        days = a.totals.currentStreak,
                        end = if (todayActive) today else BellFeed.addDays(today, -1),
                        lost = BellFeed.lostStreak(active, today),
                    )
                    val view = StreakView(a.totals.currentStreak, a.totals.longestStreak, a.days.takeLast(7).map { it.date to it.active })
                    patch(who, { i -> i.copy(streak = streak, streakRead = true) }, view)
                }
                .onFailure { patch(who, { i -> i.copy(streakRead = true) }) }
        }
    }

    private fun gradesFrom(subjects: List<SubjectGrades>): List<BellFeed.GradeIn> = subjects.flatMap { s ->
        s.grades.map { g ->
            BellFeed.GradeIn(g.id, s.subjectName, s.lessonId, g.markDisplayValue, g.date, g.examType, GradeEntryOrder.enteredAt(g))
        }
    }

    /** Builds the feed from what is read; a source read for the first time settles what is old. */
    private fun publish() {
        val now = System.currentTimeMillis()
        show(BellFeed.build(input, now), now)
    }

    private fun show(built: BellFeed.Feed, now: Long) {
        _waiting.value = Waiting(
            todos = input.todos?.count { !it.done } ?: 0,
            reminders = input.reminders?.count { it.remindAt >= now } ?: 0,
        )
        val feed = BellFeed.withoutCleared(built, seen.cleared)
        val settled = BellFeed.settleSeen(seen, feed, loaded(), now)
        if (settled != seen) saveSeen(settled, republish = false)
        val fresh = BellFeed.freshKeys(feed, seen)
        val counted = synced && reading.isEmpty()
        // Without a connection only part of it is known: shown, but not for the next start.
        if (counted && !appState.isOffline.value) keepCount(fresh.size)
        _state.update {
            val shown = if (counted) it.copy(newCount = fresh.size, counted = true) else it
            shown.copy(feed = feed, fresh = fresh, loading = loaded().isEmpty(), now = now)
        }
    }

    private fun saveSeen(next: BellFeed.SeenState, republish: Boolean = true) {
        if (next == seen) return
        seen = next
        writeSeen(owner, next)
        if (republish) publish()
        schedulePush()
    }

    // ── The account's marks ─────────────────────────────────────────────────

    private fun pull(session: UserSession) {
        val token = session.apiToken
        if (token == null) {
            // On its way: the token brings the marks, and nothing flashes up as new before.
            if (appState.catchingUp.value) return
            synced = true
            publish()
            return
        }
        if (System.currentTimeMillis() - pulledAt < 30_000L) return
        pulledAt = System.currentTimeMillis()
        val who = owner
        // The badge waits for the account's marks (at most 4 s), so another device's clearing
        // never flashes up as new. No longer for what does not come either.
        scope.launch {
            delay(4_000)
            if (who == owner && (!synced || reading.isNotEmpty())) { synced = true; reading.clear(); publish() }
        }
        scope.launch {
            runCatching { backendClient.bellMarks(token) }
                .onSuccess { marks ->
                    if (who != owner) return@onSuccess
                    remoteSeen.addAll(marks.seen)
                    remoteCleared.addAll(marks.cleared)
                    remoteRead = true
                    seen = BellFeed.mergeRemote(seen, marks.seen, marks.cleared)
                    writeSeen(owner, seen)
                    schedulePush()
                }
            if (who == owner) { synced = true; publish() }
        }
    }

    private fun schedulePush() {
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(800)
            val session = appState.session.value ?: return@launch
            val token = session.apiToken ?: return@launch
            if (!remoteRead || session.username.lowercase() != owner) return@launch
            val seenDue = seen.keys.filter { it !in remoteSeen && it !in seen.cleared }.take(400)
            val clearedDue = seen.cleared.filter { it !in remoteCleared }.take(400)
            if (seenDue.isEmpty() && clearedDue.isEmpty()) return@launch
            runCatching { backendClient.markBell(BackendClient.BellMarks(seenDue, clearedDue), token) }
                .onSuccess {
                    remoteSeen.addAll(seenDue)
                    remoteSeen.addAll(clearedDue)
                    remoteCleared.addAll(clearedDue)
                }
        }
    }

    // ── On the device ──────────────────────────────────────────────────────

    private fun readSeen(who: String): BellFeed.SeenState = runCatching {
        val o = JSONObject(prefs.getString("seen_$who", null) ?: return BellFeed.SeenState())
        fun list(name: String) = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        BellFeed.SeenState(
            keys = list("keys"),
            sources = list("sources").mapNotNull { s -> BellFeed.Source.entries.firstOrNull { it.name == s } },
            cleared = list("cleared"),
        )
    }.getOrDefault(BellFeed.SeenState())

    /** What the badge says, for the next start. */
    private fun keepCount(count: Int) {
        if (owner.isEmpty() || count == kept) return
        kept = count
        prefs.edit().putInt("count_$owner", count).apply()
    }

    private fun writeSeen(who: String, s: BellFeed.SeenState) {
        if (who.isEmpty()) return
        val o = JSONObject()
            .put("keys", JSONArray(s.keys))
            .put("sources", JSONArray(s.sources.map { it.name }))
            .put("cleared", JSONArray(s.cleared))
        prefs.edit().putString("seen_$who", o.toString()).apply()
    }
}
