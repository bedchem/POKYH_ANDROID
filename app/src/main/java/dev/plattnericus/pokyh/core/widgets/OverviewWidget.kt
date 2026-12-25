package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import java.time.LocalDate

/** What the overview is put together from. */
internal data class Everything(val timetable: TimetableSnapshot, val grades: GradesSnapshot, val messages: MessagesSnapshot, val todos: TodosSnapshot, val menu: MenuSnapshot)

/**
 * The day as Home shows it: the app's tiles on its page, each opening its own, the lesson that counts
 * first, then the average, messages, to-dos and the menu.
 */
class OverviewWidget : PokyhWidget<Any>() {
    override suspend fun read(bridge: WidgetDataBridge): Any =
        Everything(bridge.readTimetable(), bridge.readGrades(), bridge.readMessages(), bridge.readTodos(), bridge.readMenu())

    override fun ownerOf(data: Any) = (data as Everything).timetable.owner

    @Composable
    override fun Content(data: Any, now: Long) {
        val all = data as Everything
        val size = LocalSize.current
        val owner = all.timetable.owner
        if (all.timetable.generatedAtEpochMs == 0L && all.menu.generatedAtEpochMs == 0L) return NeverOpened(Tones.periwinkle, PokyhDestinations.HOME)
        val width = size.width - EDGE * 2
        val height = size.height - EDGE * 2
        val t = I18n.s.widget
        val meal = WidgetRules.meal(all.menu, WidgetRules.timeOf(now))
        val bits = listOf(
            Bit(t.grades, if (all.grades.hasData) Fmt.num(all.grades.average) else "–", Tones.periwinkle, PokyhDestinations.GRADES),
            Bit(t.messages, all.messages.unread.toString(), Tones.blush, PokyhDestinations.MESSAGES),
            Bit(t.todos, WidgetRules.openTodos(all.todos).size.toString(), Tones.sage, PokyhDestinations.TODOS),
        )
        Box(GlanceModifier.fillMaxSize().outer(Tones.page).opens(PokyhDestinations.HOME, owner).padding(EDGE)) {
            when (room()) {
                Room.Strip, Room.Small, Room.Tall -> LessonTile(all.timetable, now, DpSize(width, height))
                Room.Wide -> Row(GlanceModifier.fillMaxSize()) {
                    val left = width * 0.46f
                    val right = width - left - BETWEEN
                    LessonTile(all.timetable, now, DpSize(left, height))
                    Across(BETWEEN)
                    val each = DpSize((right - BETWEEN) / 2, (height - BETWEEN) / 2)
                    // Four in a square when their names fit into it, otherwise as rows.
                    if (each.width >= 84.dp && each.height >= 58.dp) {
                        Column {
                            Row { BitTile(bits[0], owner, each); Across(BETWEEN); BitTile(bits[1], owner, each) }
                            Gap(BETWEEN)
                            Row {
                                BitTile(bits[2], owner, if (meal == null) DpSize(right, each.height) else each)
                                if (meal != null) { Across(BETWEEN); MealTile(meal, all.menu.owner, each) }
                            }
                        }
                    } else {
                        val rows = ((height + BETWEEN) / (42.dp + BETWEEN)).toInt().coerceIn(1, 3)
                        val high = (height - BETWEEN * (rows - 1)) / rows
                        Column { bits.take(rows).forEachIndexed { i, bit -> if (i > 0) Gap(BETWEEN); BitRow(bit, owner, DpSize(right, high)) } }
                    }
                }
                Room.Large -> Column(GlanceModifier.fillMaxSize()) {
                    val free = height - BETWEEN * if (meal == null) 1 else 2
                    val middle = (free * 0.30f).coerceIn(62.dp, 96.dp)
                    val low = if (meal == null) 0.dp else (free * 0.26f).coerceIn(52.dp, 110.dp)
                    LessonTile(all.timetable, now, DpSize(width, free - middle - low))
                    Gap(BETWEEN)
                    val each = DpSize((width - BETWEEN * 2) / 3, middle)
                    Row { bits.forEachIndexed { i, bit -> if (i > 0) Across(BETWEEN); BitTile(bit, owner, each) } }
                    if (meal != null) {
                        Gap(BETWEEN)
                        MealTile(meal, all.menu.owner, DpSize(width, low))
                    }
                }
            }
        }
    }
}

class OverviewWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewWidget()
}

private class Bit(val label: String, val value: String, val tone: Tone, val route: String)

@Composable
private fun LessonTile(timetable: TimetableSnapshot, now: Long, size: DpSize) {
    val lesson = WidgetRules.nextUp(timetable, now)
    Box(GlanceModifier.width(size.width).height(size.height).opens(PokyhDestinations.TIMETABLE, timetable.owner)) {
        if (lesson != null) LessonCell(lesson, now, size)
        else Box(GlanceModifier.fillMaxSize().filled(Tones.periwinkle.fill, INNER)) { QuietIn(I18n.s.system.widgetNoMore, Tones.periwinkle, size, Poses.happy, shades = true) }
    }
}

/** One of Home's tiles, small: its name, and the number that counts on its ground. */
@Composable
private fun BitTile(bit: Bit, owner: String, size: DpSize) {
    val pad = if (size.height < 70.dp) 8.dp else 11.dp
    val side = 11.dp
    val inner = size.width - side * 2
    Column(GlanceModifier.width(size.width).height(size.height).filled(bit.tone.fill, INNER).opens(bit.route, owner).padding(horizontal = side, vertical = pad)) {
        SayFitting(bit.label, listOf(14f, 13f, 12f, 11f, 10f), bit.tone.ink, 700, inner)
        Spacer(GlanceModifier.defaultWeight())
        SayFitting(bit.value, listOf(26f, 24f, 22f, 20f, 18f, 16f), bit.tone.ink, 800, inner, high = size.height - pad * 2 - highOf(14f))
    }
}

/** The same in one line: the name, and the number at its end. */
@Composable
private fun BitRow(bit: Bit, owner: String, size: DpSize) {
    val value = widthOf(bit.value, 16f, 800)
    val name = size.width - 28.dp - value - 6.dp
    Row(GlanceModifier.width(size.width).height(size.height).filled(bit.tone.fill, if (size.height < 46.dp) 16.dp else INNER).opens(bit.route, owner).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(name + 6.dp)) { SayFitting(bit.label, listOf(14f, 13f, 12f, 11f), bit.tone.ink, 700, name) }
        Say(bit.value, 16f, bit.tone.ink, 800, value + 2.dp)
    }
}

@Composable
private fun MealTile(meal: MenuDaySnapshot, owner: String, size: DpSize) {
    val lead = WidgetRules.lead(meal)
    val dish = lead.name
    val day = dayLabel(LocalDate.parse(meal.date))
    val tone = Tones.butter
    Box(GlanceModifier.width(size.width).height(size.height).filled(tone.fill, INNER).opens(PokyhDestinations.MENSA, owner)) {
        if (size.width < 230.dp) {
            // As the tiles beside it: what it is, and the dish if it can be read there.
            Column(GlanceModifier.fillMaxSize().padding(horizontal = 11.dp, vertical = if (size.height < 70.dp) 8.dp else 11.dp)) {
                val inner = size.width - 22.dp
                val free = size.height - 24.dp - highOf(14f)
                SayFitting(I18n.s.widget.mensa, listOf(14f, 13f, 12f, 11f, 10f), tone.ink, 700, inner)
                Spacer(GlanceModifier.defaultWeight())
                val sizes = listOf(13f, 12f, 11f, 10.5f)
                if (fitting(dish, sizes, 600, inner, 2, free) != null) SayFitting(dish, sizes, tone.soft, 600, inner, lines = 2, high = free) else SayFitting(day, sizes, tone.soft, 600, inner)
            }
        } else {
            val side = if (lead.photo == null) 0.dp else size.height - 16.dp
            Row(GlanceModifier.fillMaxSize().padding(start = if (side > 0.dp) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (side > 0.dp) {
                    Plate(lead, side)
                    Across(12.dp)
                }
                Two(dish, day, tone.ink, tone.soft, size.width - 28.dp - if (side > 0.dp) side + 6.dp else 0.dp, size.height - 16.dp, size = 16f, weight = 800)
            }
        }
    }
}
