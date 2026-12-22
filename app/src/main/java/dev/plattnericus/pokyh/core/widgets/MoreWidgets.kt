package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.ui.mensa.MensaSchedule
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.gradeColorSimple
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.datetime.LocalDate

// The iOS app's other widgets (POKYH_IOS/Widgets): the day's lessons, messages, everything at a
// glance, the Mensa, and to-dos that can be ticked off. Each draws the snapshot the app stored
// last (WidgetDataBridge); none of them asks the network.

// ── Today ───────────────────────────────────────────────────────────────────

class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = context.widgetGraph().widgetDataBridge().readTimetable()
        provideContent {
            GlanceTheme {
                val t = I18n.s.widget
                val now = System.currentTimeMillis()
                val lessons = WidgetRules.lessonsToday(snapshot, now)
                WidgetFrame(t.today, PokyhDestinations.TIMETABLE, snapshot.owner) {
                    when {
                        snapshot.generatedAtEpochMs == 0L -> WidgetNote(t.openApp)
                        lessons.isEmpty() -> WidgetNote(t.noLessons)
                        else -> {
                            lessons.take(LINES).forEachIndexed { i, lesson ->
                                if (i > 0) Spacer(GlanceModifier.height(8.dp))
                                LessonRow(lesson, current = lesson.startEpochMs <= now)
                            }
                            More(lessons.size - LINES)
                        }
                    }
                }
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

// ── Messages ────────────────────────────────────────────────────────────────

class MessagesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = context.widgetGraph().widgetDataBridge().readMessages()
        provideContent {
            GlanceTheme {
                val t = I18n.s.widget
                WidgetFrame(t.messages, PokyhDestinations.MESSAGES, snapshot.owner, trailing = snapshot.unread.takeIf { it > 0 }?.let(t.unread)) {
                    when {
                        snapshot.generatedAtEpochMs == 0L -> WidgetNote(t.openApp)
                        snapshot.recent.isEmpty() -> WidgetNote(t.noMessages)
                        else -> snapshot.recent.take(LINES).forEachIndexed { i, m ->
                            if (i > 0) Spacer(GlanceModifier.height(8.dp))
                            WidgetLine(m.sender, m.subject, GlanceModifier.fillMaxWidth().opens(PokyhDestinations.messageDetail(m.id), snapshot.owner), strong = !m.read)
                        }
                    }
                }
            }
        }
    }
}

class MessagesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MessagesWidget()
}

// ── To-dos ──────────────────────────────────────────────────────────────────

class TodosWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = context.widgetGraph().widgetDataBridge().readTodos()
        provideContent {
            GlanceTheme {
                val t = I18n.s.widget
                val open = WidgetRules.openTodos(snapshot)
                WidgetFrame(t.todos, PokyhDestinations.TODOS, snapshot.owner, trailing = open.size.takeIf { it > 0 }?.let(t.open)) {
                    when {
                        snapshot.generatedAtEpochMs == 0L -> WidgetNote(t.openApp)
                        open.isEmpty() -> WidgetNote(t.allDone)
                        else -> {
                            open.take(LINES).forEachIndexed { i, todo ->
                                if (i > 0) Spacer(GlanceModifier.height(6.dp))
                                TodoRow(todo)
                            }
                            More(open.size - LINES)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodoRow(todo: TodoSnapshot) {
    val t = I18n.s.widget
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CheckBox(
            checked = false,
            onCheckedChange = actionRunCallback<TickTodo>(actionParametersOf(TickTodo.ID to todo.id)),
            modifier = GlanceModifier.semantics { contentDescription = t.tickOff(todo.title) },
        )
        Spacer(GlanceModifier.width(8.dp))
        WidgetLine(todo.title, todo.dueEpochMs?.let(::due), GlanceModifier.defaultWeight())
    }
}

/** "Heute, 14:00"; an overdue one says so. */
private fun due(at: Long): String {
    val local = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val day = "${MensaSchedule.label(LocalDate(local.year, local.monthValue, local.dayOfMonth), short = true)}, ${clockOf(at)}"
    return if (at < System.currentTimeMillis()) "$day · ${I18n.s.widget.overdue}" else day
}

class TodosWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodosWidget()
}

/** Ticked off in the widget: gone from it at once, sent as soon as the account's session is there. */
class TickTodo : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ID] ?: return
        val graph = context.widgetGraph()
        val owner = graph.widgetDataBridge().tickTodo(id) ?: return
        graph.outbox().tickTodo(owner, id)
    }

    companion object {
        val ID = ActionParameters.Key<String>("todo")
    }
}

// ── Mensa ───────────────────────────────────────────────────────────────────

class MensaWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = context.widgetGraph().widgetDataBridge().readMenu()
        provideContent {
            GlanceTheme {
                val t = I18n.s.widget
                val meal = WidgetRules.meal(snapshot, LocalDateTime.now())
                WidgetFrame(t.mensa, PokyhDestinations.MENSA, snapshot.owner, trailing = meal?.let { MensaSchedule.label(LocalDate.parse(it.date), short = true) }) {
                    when {
                        snapshot.generatedAtEpochMs == 0L -> WidgetNote(t.openApp)
                        meal == null -> WidgetNote(t.noMenu)
                        else -> {
                            meal.dishes.take(LINES).forEachIndexed { i, dish ->
                                if (i > 0) Spacer(GlanceModifier.height(6.dp))
                                Text(dish, maxLines = 2, style = TextStyle(fontSize = 14.sp, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium, color = GlanceTheme.colors.onBackground))
                            }
                            More(meal.dishes.size - LINES)
                        }
                    }
                }
            }
        }
    }
}

class MensaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MensaWidget()
}

// ── Overview ────────────────────────────────────────────────────────────────

/** The lesson that counts now, the average and what is unread, each opening its own page. */
class OverviewWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val bridge = context.widgetGraph().widgetDataBridge()
        val timetable = bridge.readTimetable()
        val grades = bridge.readGrades()
        val messages = bridge.readMessages()
        val todos = bridge.readTodos()
        provideContent {
            GlanceTheme {
                val t = I18n.s.widget
                val now = System.currentTimeMillis()
                val lesson = WidgetRules.lessonNow(timetable, now)
                WidgetFrame(t.overview, PokyhDestinations.HOME, timetable.owner) {
                    when {
                        timetable.generatedAtEpochMs == 0L -> WidgetNote(t.openApp)
                        lesson == null -> WidgetNote(t.noLessons)
                        else -> LessonRow(lesson, current = lesson.startEpochMs <= now)
                    }
                    Spacer(GlanceModifier.height(12.dp))
                    Row(GlanceModifier.fillMaxWidth()) {
                        Figure(t.average, if (grades.hasData) Fmt.num(grades.average) else "–", PokyhDestinations.GRADES, grades.owner, if (grades.hasData) ColorProvider(gradeColorSimple(grades.average)) else null)
                        Figure(t.messages, messages.unread.toString(), PokyhDestinations.MESSAGES, messages.owner, ColorProvider(Brand.accent).takeIf { messages.unread > 0 })
                        Figure(t.todos, WidgetRules.openTodos(todos).size.toString(), PokyhDestinations.TODOS, todos.owner)
                    }
                }
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.Figure(label: String, value: String, route: String, owner: String, color: ColorProvider? = null) {
        androidx.glance.layout.Column(GlanceModifier.defaultWeight().opens(route, owner)) {
            Text(value, maxLines = 1, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color ?: GlanceTheme.colors.onBackground))
            Text(label, maxLines = 1, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
        }
    }
}

class OverviewWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewWidget()
}

private const val LINES = 4

@Composable
private fun More(count: Int) {
    if (count <= 0) return
    Spacer(GlanceModifier.height(6.dp))
    Text(I18n.s.widget.more(count), style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
}
