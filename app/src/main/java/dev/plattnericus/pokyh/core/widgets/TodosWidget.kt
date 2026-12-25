package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import kotlinx.coroutines.flow.first

/** What is open, to tick off right there, and one to add another. */
class TodosWidget : PokyhWidget<TodosSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTodos()
    override fun ownerOf(data: TodosSnapshot) = data.owner

    @Composable
    override fun Content(data: TodosSnapshot, now: Long) {
        val size = LocalSize.current
        val t = I18n.s.widget
        val route = PokyhDestinations.TODOS
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.sage, route)
        val open = WidgetRules.openTodos(data)
        if (open.isEmpty()) return Quiet(t.allDone, Tones.sage, route, data.owner, Poses.cheer)
        val room = room()
        val tone = if (room == Room.Strip || room == Room.Small) Tones.sage else Tones.card
        Surface(tone, route, data.owner) {
            if (room == Room.Strip) {
                val more = if (open.size > 1 && size.width > 200.dp) "+${open.size - 1}" else null
                val pill = more?.let { pillWidth(it) + 8.dp } ?: 0.dp
                Row(GlanceModifier.fillMaxSize().padding(end = PAD), verticalAlignment = Alignment.CenterVertically) {
                    TodoLine(open.first(), now, tone, size.width - PAD - pill, size.height)
                    if (more != null) {
                        Across(8.dp)
                        Pill(more, tone.button, tone.ink, pill)
                    }
                }
            } else {
                Column(GlanceModifier.fillMaxSize()) {
                    Head(t.todos, t.open(open.size), size.width, tone) {
                        val press = Press(t.newTodo, PokyhDestinations.todosNew(), data.owner)
                        if (tone === Tones.card) Round(PokyhIcons.add, Tones.periwinkle.fill, Tones.periwinkle.ink, press) else Round(PokyhIcons.add, tone.button, tone.ink, press)
                    }
                    Rows(open.take(MOST), { it.id.hashCode().toLong() }, size.height - headHigh(true) - EDGE, 42.dp, 56.dp) { todo, each ->
                        Box(GlanceModifier.fillMaxSize().opens(route, data.owner), contentAlignment = Alignment.CenterStart) { TodoLine(todo, now, tone, size.width - PAD, each) }
                    }
                }
            }
        }
    }

    private companion object {
        const val MOST = 15
    }
}

/** The circle to tick it off, what it is, and until when. */
@Composable
private fun TodoLine(todo: TodoSnapshot, now: Long, tone: Tone, width: Dp, height: Dp) {
    val t = I18n.s.widget
    val ring = 22.dp
    Row(GlanceModifier.width(width), verticalAlignment = Alignment.CenterVertically) {
        // The circle is small, what one can hit around it isn't.
        Box(GlanceModifier.size(TARGET, minOf(TARGET, height)).clickable(actionRunCallback<TickTodo>(actionParametersOf(TickTodo.ID to todo.id))), contentAlignment = Alignment.Center) {
            val density = LocalLook.current.density
            val hue = if (tone === Tones.card) Tones.faint else tone.ink
            Image(ImageProvider(WidgetPaint.circle((ring.value * density).toInt(), 2f * density)), t.tickOff(todo.title), hue.part, GlanceModifier.size(ring), ContentScale.Fit, hue.tint)
        }
        val at = todo.dueEpochMs
        val late = at != null && at < now
        val due = at?.let { "${dayLabel(WidgetRules.dayOf(it))}, ${clockOf(it)}" }.orEmpty()
        Two(todo.title, if (late) "$due · ${t.overdue}" else due, tone.ink, if (late) Tones.blush.ink else tone.soft, width - TARGET, height, weight = 600)
    }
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
