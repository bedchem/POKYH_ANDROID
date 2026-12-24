package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons

/** What is open, to tick off right there, and one to add another. */
class TodosWidget : PokyhWidget<TodosSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTodos()
    override fun ownerOf(data: TodosSnapshot) = data.owner

    @Composable
    override fun Content(data: TodosSnapshot, now: Long) {
        val size = LocalSize.current
        val t = I18n.s.widget
        val tone = Tones.sage
        val route = PokyhDestinations.TODOS
        if (data.generatedAtEpochMs == 0L) return NeverOpened(tone, route)
        val open = WidgetRules.openTodos(data)
        if (open.isEmpty()) return Quiet(t.allDone, tone, route, data.owner, Poses.cheer)
        if (room() == Room.Strip) {
            return Tile(tone, route, data.owner, padding = 0.dp) {
                Row(GlanceModifier.fillMaxSize().padding(start = 8.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val more = open.size - 1
                    val pill = if (more > 0 && size.width > 200.dp) 50.dp else 0.dp
                    TodoLine(open.first(), now, tone, size.width - 22.dp - pill, large = true)
                    if (pill > 0.dp) Pill("+$more", tone, width = pill)
                }
            }
        }
        val compact = size.width < 230.dp
        Tile(tone, route, data.owner, padding = 8.dp) {
            val width = size.width - 16.dp
            Column(GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
                    Head(t.open(open.size), tone, width - 12.dp, endWidth = 36.dp) {
                        Round(PokyhIcons.add, tone, 36.dp, GlanceModifier.opens(PokyhDestinations.todosNew(), data.owner), says = t.newTodo, fill = tone.ink, ink = tone.fill)
                    }
                }
                Box(GlanceModifier.fillMaxWidth().defaultWeight().filled(Tones.veil, 18.dp).padding(horizontal = 4.dp, vertical = 3.dp)) {
                    LazyColumn(GlanceModifier.fillMaxSize()) {
                        items(open.take(MOST), itemId = { it.id.hashCode().toLong() }) { todo ->
                            Box(GlanceModifier.fillMaxWidth().opens(route, data.owner)) { TodoLine(todo, now, tone, width - 8.dp, large = !compact) }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val MOST = 15
    }
}

@Composable
private fun TodoLine(todo: TodoSnapshot, now: Long, tone: Tone, width: Dp, large: Boolean) {
    val t = I18n.s.widget
    val tick = if (large) 44.dp else 36.dp
    val ring = if (large) 22.dp else 19.dp
    Row(GlanceModifier.width(width).padding(vertical = if (large) 0.dp else 1.dp), verticalAlignment = Alignment.CenterVertically) {
        // The circle is small, what one can hit around it isn't.
        Box(GlanceModifier.size(tick).clickable(actionRunCallback<TickTodo>(actionParametersOf(TickTodo.ID to todo.id))), contentAlignment = Alignment.Center) {
            val density = LocalLook.current.density
            Image(ImageProvider(WidgetPaint.circle((ring.value * density).toInt(), 2.2f * density)), t.tickOff(todo.title), GlanceModifier.size(ring), colorFilter = ColorFilter.tint(tone.ink.provider))
        }
        val words = width - tick - 8.dp
        Column(GlanceModifier.width(words)) {
            Say(todo.title, if (large) 14.5f else 13f, tone.ink, 700, words)
            todo.dueEpochMs?.let { at ->
                val late = at < now
                val day = "${dayLabel(WidgetRules.dayOf(at))}, ${clockOf(at)}"
                Say(if (late) "$day · ${t.overdue}" else day, if (large) 12f else 11f, if (late) Tones.alarm else tone.soft, if (late) 700 else 500, words)
            }
        }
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
