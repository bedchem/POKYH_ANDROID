package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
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
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import java.time.LocalDate

/** What the overview is put together from. */
internal data class Everything(val timetable: TimetableSnapshot, val grades: GradesSnapshot, val messages: MessagesSnapshot, val todos: TodosSnapshot, val menu: MenuSnapshot)

/** The day in small tiles, each opening its own page: the lesson that counts, the average, messages, to-dos and the menu. */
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
        val pad = 7.dp
        val gap = 6.dp
        val width = size.width - pad * 2
        val height = size.height - pad * 2
        val average = Bit(PokyhIcons.tabGrades, I18n.s.widget.average, if (all.grades.hasData) Fmt.num(all.grades.average) else "–", Tones.butter, PokyhDestinations.GRADES)
        val messages = Bit(PokyhIcons.topMessages, I18n.s.widget.messages, all.messages.unread.toString(), Tones.blush, PokyhDestinations.MESSAGES)
        val todos = Bit(PokyhIcons.todos, I18n.s.widget.todos, WidgetRules.openTodos(all.todos).size.toString(), Tones.sage, PokyhDestinations.TODOS)
        val bits = listOf(average, messages, todos)
        Box(GlanceModifier.fillMaxSize().outer(Tones.paper.fill).opens(PokyhDestinations.HOME, owner).padding(pad)) {
            when (room()) {
                Room.Strip -> Row(GlanceModifier.fillMaxSize()) {
                    val each = 52.dp
                    val shown = if (width > 230.dp) bits else emptyList()
                    LessonTile(all.timetable, now, width - (each + gap) * shown.size, height)
                    shown.forEach {
                        Across(gap)
                        SmallBit(it, owner, each, height)
                    }
                }
                Room.Small -> Column(GlanceModifier.fillMaxSize()) {
                    val low = 50.dp
                    LessonTile(all.timetable, now, width, height - low - gap)
                    Gap(gap)
                    val each = (width - gap * 2) / 3
                    Row { bits.forEachIndexed { i, it -> if (i > 0) Across(gap); SmallBit(it, owner, each, low) } }
                }
                Room.Wide -> Row(GlanceModifier.fillMaxSize()) {
                    val left = width * 0.47f
                    LessonTile(all.timetable, now, left, height)
                    Across(gap)
                    val each = (width - left - gap * 2) / 2
                    val high = (height - gap) / 2
                    Column {
                        Row { BigBit(average, owner, each, high); Across(gap); BigBit(messages, owner, each, high) }
                        Gap(gap)
                        Row {
                            val meal = WidgetRules.meal(all.menu, WidgetRules.timeOf(now))
                            BigBit(todos, owner, if (meal == null) each * 2 + gap else each, high)
                            if (meal != null) { Across(gap); MealTile(meal, all.menu.owner, each, high) }
                        }
                    }
                }
                Room.Tall, Room.Large -> Column(GlanceModifier.fillMaxSize()) {
                    val meal = WidgetRules.meal(all.menu, WidgetRules.timeOf(now))
                    val high = if (width < 230.dp) 54.dp else 76.dp
                    val low = if (meal == null) 0.dp else (height * 0.27f).coerceIn(70.dp, 130.dp)
                    val top = height - high - gap - (if (meal == null) 0.dp else low + gap)
                    LessonTile(all.timetable, now, width, top)
                    Gap(gap)
                    val each = (width - gap * 2) / 3
                    Row { bits.forEachIndexed { i, it -> if (i > 0) Across(gap); if (width < 230.dp) SmallBit(it, owner, each, high) else BigBit(it, owner, each, high) } }
                    if (meal != null) {
                        Gap(gap)
                        MealTile(meal, all.menu.owner, width, low)
                    }
                }
            }
        }
    }
}

class OverviewWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewWidget()
}

private class Bit(val icon: ImageVector, val label: String, val value: String, val tone: Tone, val route: String)

private val INNER = 20.dp

@Composable
private fun LessonTile(timetable: TimetableSnapshot, now: Long, width: Dp, height: Dp) {
    val lesson = WidgetRules.nextUp(timetable, now)
    val tone = lesson?.let(::toneOf) ?: Tones.periwinkle
    Box(GlanceModifier.width(width).height(height).filled(tone.fill, INNER).opens(PokyhDestinations.TIMETABLE, timetable.owner)) {
        when {
            lesson == null -> {
                Box(GlanceModifier.fillMaxSize().padding(end = 8.dp), contentAlignment = Alignment.BottomEnd) { Mascot(Poses.happy, minOf(width * 0.36f, height * 0.5f, 84.dp), shades = true) }
                Box(GlanceModifier.padding(12.dp)) { SayFitting(I18n.s.system.widgetNoMore, listOf(18f, 16f, 14f, 12f), tone.ink, 800, width - 24.dp, lines = 2) }
            }
            height < 100.dp -> Column(GlanceModifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Say(statusOf(lesson, now), 11f, tone.soft, 700, width - 24.dp)
                Say(nameOf(lesson, 18), if (height < 74.dp) 15f else 18f, tone.ink, 800, width - 24.dp)
                Say(listOf(clockOf(lesson.startEpochMs), lesson.room).filter { it.isNotEmpty() }.joinToString(" · "), 12f, tone.soft, 600, width - 24.dp)
            }
            else -> LessonHero(lesson, now, tone, DpSize(width, height))
        }
    }
}

/** An icon over its number. */
@Composable
private fun SmallBit(bit: Bit, owner: String, width: Dp, height: Dp) {
    Column(
        GlanceModifier.width(width).height(height).filled(bit.tone.fill, 16.dp).opens(bit.route, owner),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(bit.icon, bit.tone.soft, 15.dp, says = bit.label)
        Gap(1.dp)
        SayFitting(bit.value, listOf(16f, 14f, 12f), bit.tone.ink, 800, width - 6.dp)
    }
}

/** The number large, what it counts under it. */
@Composable
private fun BigBit(bit: Bit, owner: String, width: Dp, height: Dp) {
    val inner = width - 22.dp
    Column(GlanceModifier.width(width).height(height).filled(bit.tone.fill, INNER).opens(bit.route, owner).padding(horizontal = 11.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SayFitting(bit.value, if (height > 72.dp) listOf(25f, 21f, 18f, 15f) else listOf(21f, 18f, 15f), bit.tone.ink, 800, inner - 20.dp)
            Spacer(GlanceModifier.defaultWeight())
            Glyph(bit.icon, bit.tone.soft, 17.dp)
        }
        Spacer(GlanceModifier.defaultWeight())
        SayFitting(bit.label, listOf(12f, 11f, 10f), bit.tone.soft, 700, inner)
    }
}

@Composable
private fun MealTile(meal: MenuDaySnapshot, owner: String, width: Dp, height: Dp) {
    val day = dayLabel(LocalDate.parse(meal.date))
    val lead = WidgetRules.lead(meal)
    val photo = dishPhoto(meal.photo)
    Box(GlanceModifier.width(width).height(height).filled(Tones.butter.fill, INNER).opens(PokyhDestinations.MENSA, owner)) {
        if (photo != null) Photo(photo, width, height, Corners.All, shaded = true, radius = INNER)
        val ink = if (photo != null) same(androidx.compose.ui.graphics.Color.White) else Tones.butter.ink
        Column(GlanceModifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 9.dp)) {
            if (photo == null) Glyph(PokyhIcons.mensa, Tones.butter.soft, 17.dp)
            Spacer(GlanceModifier.defaultWeight())
            if (height > 84.dp) Say(day, 11.5f, ink.alpha(0.84f), 700, width - 22.dp)
            SayFitting(lead, if (width > 230.dp) listOf(17f, 15f, 13f) else listOf(12.5f, 11f), ink, 800, width - 22.dp, lines = if (height > 58.dp && width < 230.dp) 2 else 1)
        }
    }
}
