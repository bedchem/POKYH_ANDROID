package dev.plattnericus.pokyh.core.widgets

import kotlinx.coroutines.delay
import android.content.ComponentName
import android.appwidget.AppWidgetManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.calm.Work
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.live.LessonNotice
import dev.plattnericus.pokyh.core.live.LessonNoticeReceiver
import dev.plattnericus.pokyh.core.util.GradeMath
import dev.plattnericus.pokyh.core.util.toLocalDate
import dev.plattnericus.pokyh.core.util.weighted
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.data.model.MessagePreview
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.storage.DiskCache
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.ui.theme.SubjectHues
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toInstant

/**
 * `WidgetBridge.swift`, ported — publishes a trimmed snapshot for the home-screen widgets to
 * [DiskCache] and has Glance draw them again as soon as they can be seen: at once from the
 * background, else when the app leaves the screen ([Unseen]).
 */
@Singleton
class WidgetDataBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val diskCache: DiskCache,
    private val prefsStore: PreferencesStore,
    private val lessonNotice: LessonNotice,
) {

    private val _turn = MutableStateFlow(0)

    /** Goes up with every change, for the widgets the launcher is still holding on to. */
    val turn: StateFlow<Int> = _turn.asStateFlow()

    /** Two changes at once (a tick in the widget while the list reloads) must not lose one. */
    private val lock = Mutex()

    /** The widgets show one account: the default one, or without one whichever was opened last. */
    private suspend fun shows(owner: String): Boolean =
        (prefsStore.defaultAccount.first() ?: prefsStore.lastUsed())?.equals(owner, ignoreCase = true) == true

    /** Whenever this week's lessons were read: the ones still to come, at most [LESSONS]. */
    suspend fun publishTimetable(entries: List<TimetableEntry>, owner: String) {
        if (!shows(owner)) return
        val now = Clock.System.now().toEpochMilliseconds()
        val lessons = entries
            .map {
                LessonSnapshot(
                    id = it.id,
                    subject = it.subjectName,
                    room = it.roomName,
                    teacher = it.teacherName,
                    startEpochMs = epochMillis(it.date, it.startTime),
                    endEpochMs = epochMillis(it.date, it.endTime),
                    isCancelled = it.isCancelled,
                    isExam = it.isExam,
                    longName = it.subjectLong,
                    hue = SubjectHues.hueFor(it.subjectName),
                )
            }
            .filter { it.endEpochMs > now }
            .sortedBy { it.startEpochMs }
            .take(LESSONS)
        val snapshot = TimetableSnapshot(now, owner, lessons)
        diskCache.write(TIMETABLE_KEY, snapshot, TimetableSnapshot.serializer())
        redrawLessons()
        lessonNotice.refresh(snapshot)
    }

    private enum class Kind(val widget: () -> GlanceAppWidget, val receiver: Class<out PokyhWidgetReceiver>) {
        NextLesson(::NextLessonWidget, NextLessonWidgetReceiver::class.java),
        Today(::TodayWidget, TodayWidgetReceiver::class.java),
        Overview(::OverviewWidget, OverviewWidgetReceiver::class.java),
        Grades(::GradesWidget, GradesWidgetReceiver::class.java),
        Messages(::MessagesWidget, MessagesWidgetReceiver::class.java),
        Todos(::TodosWidget, TodosWidgetReceiver::class.java),
        Mensa(::MensaWidget, MensaWidgetReceiver::class.java),
    }

    /** These show something new. */
    private suspend fun redraw(vararg which: Kind) = draw(unseen.due(which.asList()))

    /**
     * Asks the launcher to redraw widgets. Never fatal: some launchers (Honor's, Huawei's) answer the
     * widget service with errors where others don't. The data is stored either way; the widget picks
     * it up on its next update.
     */
    private suspend fun draw(which: List<Kind>) {
        if (which.isEmpty()) return
        _turn.update { it + 1 }
        for (kind in which) {
            // The app is back meanwhile: the rest waits once more.
            if (unseen.holds(kind)) continue
            try {
                if (putOff.remove(kind)) askAgain(kind) else kind.widget().updateAll(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.w("POKYH", "Widget ($kind) could not be redrawn", e)
            }
        }
    }

    /** What Android asked for while the app was on the screen, as it asked for it: only its own way makes a widget that is new known. */
    private fun askAgain(kind: Kind) {
        val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, kind.receiver))
        if (ids.isEmpty()) return
        context.sendBroadcast(
            Intent(context, kind.receiver).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
        )
    }

    /** The app has left the screen: the widgets are seen again, once the way home has been drawn. */
    fun appHidden() {
        val which = unseen.hidden()
        if (which.isNotEmpty()) CoroutineScope(Work.reading + CrashLog.background).launch {
            delay(WAY_HOME)
            draw(which)
        }
    }

    /** Whenever the grades were read: overall average across every grade by its weight (not a mean of
     * per-subject averages) + the 8 most recently entered grades. */
    suspend fun publishGrades(subjects: List<SubjectGrades>, owner: String) {
        if (!shows(owner)) return
        val now = Clock.System.now().toEpochMilliseconds()
        val allValues = subjects.flatMap { s -> s.grades.map { it.markDisplayValue } }.filter { it > 0 }
        val average = GradeMath.averageOf(subjects.flatMap { it.grades }.weighted())
        val recent = subjects
            .flatMap { s -> s.grades.filter { it.markDisplayValue > 0 }.map { g -> s.subjectName to g } }
            .sortedWith(dev.plattnericus.pokyh.core.util.GradeEntryOrder.comparator<Pair<String, dev.plattnericus.pokyh.data.model.GradeEntry>> { it.second })
            .take(8)
            .map { (subject, g) -> GradeItemSnapshot(g.id, subject, g.markDisplayValue, g.date) }
        val snapshot = GradesSnapshot(
            generatedAtEpochMs = now,
            owner = owner,
            average = average,
            positive = allValues.count { dev.plattnericus.pokyh.core.util.GradeScales.current.passes(it) },
            negative = allValues.count { !dev.plattnericus.pokyh.core.util.GradeScales.current.passes(it) },
            recent = recent,
        )
        diskCache.write(GRADES_KEY, snapshot, GradesSnapshot.serializer())
        redraw(Kind.Grades, Kind.Overview)
    }

    suspend fun publishMessages(inbox: List<MessagePreview>, owner: String) {
        if (!shows(owner)) return
        val recent = inbox.sortedBy { it.isRead }.take(RECENT).map { MessageSnapshot(it.id, it.senderName, it.subject, it.isRead) }
        diskCache.write(MESSAGES_KEY, MessagesSnapshot(System.currentTimeMillis(), owner, inbox.count { !it.isRead }, recent), MessagesSnapshot.serializer())
        redraw(Kind.Messages, Kind.Overview)
    }

    suspend fun publishTodos(todos: List<ApiTodo>, owner: String) {
        if (!shows(owner)) return
        val listed = todos.filterNot { it.done }.map { TodoSnapshot(it.id, it.title, it.dueAt?.let(::instantMillis), it.done) }
        changeTodos { WidgetRules.withTicks(listed, it, owner, System.currentTimeMillis()) }
    }

    /** Ticked off in the widget; whose it is, or null when it is gone or was ticked already. */
    suspend fun tickTodo(id: String): String? {
        var owner: String? = null
        changeTodos { before ->
            if (before.owner.isEmpty() || id in before.ticked || before.todos.none { it.id == id }) return@changeTodos before
            owner = before.owner
            before.copy(ticked = before.ticked + id)
        }
        return owner
    }

    /** The server turned the tick down: the to-do is open again. */
    suspend fun untickTodo(id: String) = changeTodos { it.copy(ticked = it.ticked - id) }

    private suspend fun changeTodos(change: (TodosSnapshot) -> TodosSnapshot) {
        lock.withLock { diskCache.write(TODOS_KEY, change(readTodos()), TodosSnapshot.serializer()) }
        redraw(Kind.Todos, Kind.Overview)
    }

    /** The days one eats at school, as Home has them: not those on which the school is closed. */
    suspend fun publishMenu(dishes: List<Dish>, ratings: Map<String, DishRatingsData>, owner: String) {
        if (!shows(owner)) return
        val today = java.time.LocalDate.now().toString()
        val days = dishes.filterNot { it.noSchool }.groupBy { it.date.take(10) }.filterKeys { it >= today }.toSortedMap().entries.take(DAYS)
            .map { (date, list) ->
                MenuDaySnapshot(
                    date,
                    list.map { d ->
                        val rating = ratings[d.id]
                        MenuDishSnapshot(d.name, d.extras.joinToString(", "), d.imageUrl?.ifBlank { null }, rating?.average ?: 0.0, rating?.count ?: 0)
                    },
                )
            }
        val before = readMenu()
        if (before.generatedAtEpochMs > 0L && before.owner == owner && before.days == days) return
        diskCache.write(MENU_KEY, MenuSnapshot(System.currentTimeMillis(), owner, days), MenuSnapshot.serializer())
        redraw(Kind.Mensa, Kind.Overview)
    }

    /** A removed account: nothing of it stays on the home screen. */
    suspend fun forget(account: String) {
        fun mine(owner: String) = owner.isEmpty() || owner.equals(account, ignoreCase = true)
        if (mine(readTimetable().owner)) {
            diskCache.write(TIMETABLE_KEY, TimetableSnapshot.EMPTY, TimetableSnapshot.serializer())
            lessonNotice.refresh(TimetableSnapshot.EMPTY)
        }
        if (mine(readGrades().owner)) diskCache.write(GRADES_KEY, GradesSnapshot.EMPTY, GradesSnapshot.serializer())
        if (mine(readMessages().owner)) diskCache.write(MESSAGES_KEY, MessagesSnapshot(), MessagesSnapshot.serializer())
        lock.withLock { if (mine(readTodos().owner)) diskCache.write(TODOS_KEY, TodosSnapshot(), TodosSnapshot.serializer()) }
        if (mine(readMenu().owner)) diskCache.write(MENU_KEY, MenuSnapshot(), MenuSnapshot.serializer())
        redrawAll()
    }

    /** Everything again from what is stored: time went on, or the app's language changed. */
    suspend fun redrawAll() {
        redraw(*Kind.entries.toTypedArray())
        keepTime()
        lessonNotice.refresh(readTimetable())
    }

    private suspend fun redrawLessons() {
        redraw(Kind.NextLesson, Kind.Today, Kind.Overview)
        keepTime()
    }

    /**
     * "Now" and "tomorrow" go stale by themselves: with a widget placed that says so, everything is
     * drawn again at the next such moment. It never wakes the phone up; asleep, that waits until
     * someone looks at it.
     */
    suspend fun keepTime() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, CLOCK, Intent(context, LessonNoticeReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!placed(NextLessonWidget::class.java, TodayWidget::class.java, OverviewWidget::class.java, MensaWidget::class.java, TodosWidget::class.java)) return alarms.cancel(pending)
        val at = WidgetRules.nextChange(readTimetable(), System.currentTimeMillis()) + 500
        runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, pending)
            else alarms.setWindow(AlarmManager.RTC, at, 10 * 60_000L, pending)
        }
    }

    private suspend fun placed(vararg widgets: Class<out GlanceAppWidget>): Boolean = runCatching {
        val manager = GlanceAppWidgetManager(context)
        widgets.any { manager.getGlanceIds(it).isNotEmpty() }
    }.getOrDefault(false)

    /** Whether something on this phone shows [owner]'s lessons while the app is closed. */
    suspend fun needsLessons(owner: String): Boolean = shows(owner) && (
        prefsStore.lessonNotice.first() || placed(NextLessonWidget::class.java, TodayWidget::class.java, OverviewWidget::class.java)
        )

    suspend fun refreshLessonNotice() = lessonNotice.refresh(readTimetable())

    suspend fun readTimetable(): TimetableSnapshot = diskCache.read(TIMETABLE_KEY, TimetableSnapshot.serializer()) ?: TimetableSnapshot.EMPTY
    suspend fun readGrades(): GradesSnapshot = diskCache.read(GRADES_KEY, GradesSnapshot.serializer()) ?: GradesSnapshot.EMPTY

    suspend fun readMessages(): MessagesSnapshot = diskCache.read(MESSAGES_KEY, MessagesSnapshot.serializer()) ?: MessagesSnapshot()
    suspend fun readTodos(): TodosSnapshot = diskCache.read(TODOS_KEY, TodosSnapshot.serializer()) ?: TodosSnapshot()
    suspend fun readMenu(): MenuSnapshot = diskCache.read(MENU_KEY, MenuSnapshot.serializer()) ?: MenuSnapshot()

    private fun instantMillis(iso: String): Long? = runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()

    private fun epochMillis(dateNum: Int, hhmm: Int): Long {
        val date = dateNum.toLocalDate()
        val ldt = LocalDateTime(date.year, date.month.number, date.day, hhmm / 100, hhmm % 100)
        return ldt.toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
    }

    companion object {
        /** Of the whole process: the app is on the screen before anything of it is built. */
        private val unseen = Unseen<Kind>()

        /** Those of them Android itself asked for. */
        private val putOff: MutableSet<Kind> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        /** The app comes to the screen; [appHidden] when it leaves. */
        fun appShown() = unseen.shown()

        /** Whether the widgets of [receiver] are only drawn when the app has left the screen. */
        internal fun putOff(receiver: Class<out PokyhWidgetReceiver>): Boolean {
            val kind = Kind.entries.first { it.receiver == receiver }
            return unseen.holds(kind).also { if (it) putOff += kind }
        }

        /** How long the launcher takes to come back (ms): its own animation should not stutter either. */
        private const val WAY_HOME = 700L

        private const val TIMETABLE_KEY = "widget-timetable"
        private const val GRADES_KEY = "widget-grades"
        private const val MESSAGES_KEY = "widget-messages"
        private const val TODOS_KEY = "widget-todos"
        private const val MENU_KEY = "widget-menu"

        /** A full day and the next one. */
        private const val LESSONS = 24
        private const val RECENT = 6
        private const val DAYS = 10

        /** Its own alarm, beside the lesson notice's. */
        private const val CLOCK = 4711
    }
}
