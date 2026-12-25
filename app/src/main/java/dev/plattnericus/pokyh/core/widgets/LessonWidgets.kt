package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.mensa.MensaSchedule
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.statusTone
import dev.plattnericus.pokyh.ui.theme.subjectTone
import java.time.LocalDate
import kotlinx.coroutines.flow.first

// ── Next lesson ─────────────────────────────────────────────────────────────

/** The lesson that counts now as a large cell of the timetable, with what follows it when there is room. */
class NextLessonWidget : PokyhWidget<TimetableSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTimetable()
    override fun ownerOf(data: TimetableSnapshot) = data.owner

    @Composable
    override fun Content(data: TimetableSnapshot, now: Long) {
        val size = LocalSize.current
        val route = PokyhDestinations.TIMETABLE
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.periwinkle, route)
        val lesson = WidgetRules.nextUp(data, now) ?: return Quiet(I18n.s.system.widgetNoMore, Tones.periwinkle, route, data.owner, Poses.happy, shades = true)
        val after = WidgetRules.after(data, lesson)
        val room = room()
        if (after.isEmpty() || room == Room.Small || room == Room.Strip) {
            val tone = toneOf(lesson)
            return Surface(tone, route, data.owner) { if (room == Room.Strip) LessonStrip(lesson, now, tone, size) else LessonHero(lesson, now, tone, size) }
        }
        // A piece of the timetable: the cells on a card, the one that counts the largest.
        Surface(Tones.card, route, data.owner) {
            val width = size.width - EDGE * 2
            val height = size.height - EDGE * 2
            Box(GlanceModifier.fillMaxSize().padding(EDGE)) {
                if (room == Room.Wide) {
                    val left = width * 0.52f
                    Row(GlanceModifier.fillMaxSize()) {
                        LessonCell(lesson, now, DpSize(left, height))
                        Across(BETWEEN)
                        Cells(after, width - left - BETWEEN, height)
                    }
                } else {
                    val top = (height * 0.45f).coerceIn(112.dp, 164.dp)
                    Column(GlanceModifier.fillMaxSize()) {
                        LessonCell(lesson, now, DpSize(width, top))
                        Gap(BETWEEN)
                        Cells(after, width, height - top - BETWEEN)
                    }
                }
            }
        }
    }
}

class NextLessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonWidget()
}

/** The colours a lesson has in the timetable. */
internal fun toneOf(lesson: LessonSnapshot): Tone = Tones.of { dark ->
    val cell = when {
        lesson.isCancelled -> statusTone(Brand.danger, dark)
        lesson.isExam -> statusTone(Brand.warning, dark)
        lesson.subject.isEmpty() -> statusTone(Brand.accent, dark)
        lesson.hue != null -> subjectTone(lesson.hue, dark)
        else -> subjectTone(lesson.subject, dark)
    }
    DecorativeTone(cell.fill, cell.ink)
}

/** "Mathematik" when that is short enough to be read at a glance, "M" otherwise. */
internal fun nameOf(lesson: LessonSnapshot, longest: Int = 26): String =
    lesson.longName.takeIf { it.isNotBlank() && it.length <= longest } ?: lesson.subject.ifEmpty { I18n.s.system.widgetEvent }

/** The same for a cell: "M" too where the long one would not fit into [width]. */
@Composable
private fun nameIn(lesson: LessonSnapshot, size: Float, width: Dp): String =
    nameOf(lesson, 24).let { if (lesson.subject.isNotEmpty() && widthOf(it, size, 700) > width) lesson.subject else it }

/** "Jetzt", "Als Nächstes", or the day when it is not today; and that it is an exam. */
internal fun statusOf(lesson: LessonSnapshot, now: Long): String {
    val at = when {
        lesson.startEpochMs <= now -> I18n.s.widget.now
        WidgetRules.sameDay(lesson.startEpochMs, now) -> I18n.s.widget.next
        else -> dayLabel(WidgetRules.dayOf(lesson.startEpochMs))
    }
    return if (lesson.isExam) "$at · ${I18n.s.timetable.exam}" else at
}

internal fun dayLabel(day: LocalDate): String = MensaSchedule.label(kotlinx.datetime.LocalDate(day.year, day.monthValue, day.dayOfMonth), short = true)

/** A lesson over a whole tile: when on top, its name large, where, and the time on the ground. */
@Composable
internal fun LessonHero(lesson: LessonSnapshot, now: Long, tone: Tone, size: DpSize) {
    val pad = padOf(size)
    val inner = size.width - pad * 2
    val span = "${clockOf(lesson.startEpochMs)} – ${clockOf(lesson.endEpochMs)}"
    // Until when matters more than the disc.
    val disc = hasDisc(size) && widthOf(span, 13f, 700) <= inner - DISC - 6.dp
    val ground = inner - if (disc) DISC + 6.dp else 0.dp
    // What is left between when it is and the time: the name, and where it is if that still fits.
    val free = size.height - pad * 2 - highOf(12.5f) - highOf(16f) - 6.dp
    val place = joined(lesson.room, lesson.teacher)
    val where = if (place.isNotEmpty() && free >= highOf(17f) + highOf(12.5f)) highOf(12.5f) else 0.dp
    Box(GlanceModifier.fillMaxSize()) {
        Column(GlanceModifier.fillMaxSize().padding(pad)) {
            Say(statusOf(lesson, now), 12.5f, tone.soft, 600, inner)
            val sizes = if (size.width > 230.dp) listOf(28f, 25f, 22f, 19f, 17f, 15f) else listOf(23f, 21f, 19f, 17f, 15f, 13f)
            SayFitting(nameOf(lesson), sizes, tone.ink, 800, inner, lines = 2, high = free - where)
            if (where > 0.dp) Say(place, 12.5f, tone.soft, 500, inner)
            Spacer(GlanceModifier.defaultWeight())
            SayFitting(if (widthOf(span, 12.5f, 700) <= ground) span else clockOf(lesson.startEpochMs), listOf(16f, 15f, 14f, 12.5f), tone.ink, 700, ground)
        }
        if (disc) Corner(size, tone)
    }
}

@Composable
internal fun LessonCell(lesson: LessonSnapshot, now: Long, size: DpSize) {
    val tone = toneOf(lesson)
    Box(GlanceModifier.width(size.width).height(size.height).filled(tone.fill, INNER)) {
        if (size.height < 100.dp) LessonStrip(lesson, now, tone, size) else LessonHero(lesson, now, tone, size)
    }
}

@Composable
private fun LessonStrip(lesson: LessonSnapshot, now: Long, tone: Tone, size: DpSize) {
    val status = statusOf(lesson, now)
    val pill = if (size.width > 230.dp) minOf(pillWidth(status), 130.dp) else 0.dp
    Strip(size, start = if (pill > 0.dp) pill + 8.dp else 0.dp) { words ->
        Two(nameOf(lesson, 18), joined(clockOf(lesson.startEpochMs), lesson.room), tone.ink, tone.soft, words, size.height - 6.dp, size = 17f, weight = 800)
        if (pill > 0.dp) {
            Across(8.dp)
            Pill(status, tone.button, tone.ink, pill)
        }
    }
}

/** Lessons under each other as the timetable draws them; as many as fit, over the whole height. */
@Composable
private fun Cells(lessons: List<LessonSnapshot>, width: Dp, height: Dp) =
    Stack(lessons, height + BETWEEN, 37.dp, 72.dp) { lesson, each -> Gapped { Cell(lesson, width, each - BETWEEN) } }

/** A cell stands at the top of its row: what is left of it is the gap to the next. */
@Composable
private fun Gapped(cell: @Composable () -> Unit) = Box(GlanceModifier.fillMaxHeight(), contentAlignment = Alignment.TopStart) { cell() }

/** One cell: when and what; where, if it is high enough for two lines. */
@Composable
private fun Cell(lesson: LessonSnapshot, width: Dp, height: Dp) {
    val tone = toneOf(lesson)
    val pad = 12.dp
    Row(GlanceModifier.width(width).height(height).filled(tone.fill, CELL).padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) {
        if (height < highOf(14f) + highOf(12.5f) + 8.dp) {
            val time = widthOf(clockOf(lesson.startEpochMs), 12.5f, 600) + 7.dp
            Box(GlanceModifier.width(time)) { Say(clockOf(lesson.startEpochMs), 12.5f, tone.soft, 600, time) }
            val words = width - pad * 2 - time
            Say(nameIn(lesson, 13.5f, words), 13.5f, tone.ink, 700, words, struck = lesson.isCancelled)
        } else {
            Two(nameIn(lesson, 14f, width - pad * 2), joined(clockOf(lesson.startEpochMs), lesson.room), tone.ink, tone.soft, width - pad * 2, height, size = 14f, struck = lesson.isCancelled)
        }
    }
}

private val CELL = 14.dp

// ── Today ───────────────────────────────────────────────────────────────────

/** The day's lessons as a list to scroll; once they are over, the next school day's. */
class TodayWidget : PokyhWidget<TimetableSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTimetable()
    override fun ownerOf(data: TimetableSnapshot) = data.owner

    @Composable
    override fun Content(data: TimetableSnapshot, now: Long) {
        val size = LocalSize.current
        val route = PokyhDestinations.TIMETABLE
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.card, route)
        val day = WidgetRules.schoolDay(data, now) ?: return Quiet(I18n.s.system.widgetNoMore, Tones.card, route, data.owner, Poses.happy, shades = true)
        val today = WidgetRules.sameDay(day.lessons.first().startEpochMs, now)
        val small = size.width < 230.dp
        val width = size.width - EDGE * 2
        val list = size.height - headHigh(false) - EDGE
        Surface(Tones.card, route, data.owner) {
            Column(GlanceModifier.fillMaxSize()) {
                Head(if (today) I18n.s.widget.today else dayLabel(day.date), dates(day.date, small), size.width)
                Box(GlanceModifier.padding(horizontal = EDGE)) {
                    Rows(day.lessons.take(MOST), { it.id.toLong() * 31 + it.startEpochMs / 60_000 }, list, if (small) 38.dp else 50.dp, 66.dp) { lesson, each ->
                        Box(GlanceModifier.fillMaxSize().opens(route, data.owner), contentAlignment = Alignment.TopStart) {
                            if (small) Cell(lesson, width, each - BETWEEN) else DayCell(lesson, now, width, each - BETWEEN)
                        }
                    }
                }
            }
        }
    }

    private fun dates(day: LocalDate, short: Boolean): String =
        I18n.s.common.let { c -> c.dayMonth(day.dayOfMonth, day.monthValue).let { if (short) it else "${c.weekdays[day.dayOfWeek.value - 1]}, $it" } }

    private companion object {
        const val MOST = 12
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

/** A lesson over the day's whole width: from when until when, then what and where. */
@Composable
private fun DayCell(lesson: LessonSnapshot, now: Long, width: Dp, height: Dp) {
    val tone = toneOf(lesson)
    val time = widthOf("00:00", 13.5f, 700)
    val state = when {
        lesson.isCancelled -> I18n.s.home.cancelled
        lesson.isExam -> I18n.s.timetable.exam
        lesson.startEpochMs <= now -> I18n.s.widget.now
        else -> ""
    }
    val pill = if (state.isEmpty()) 0.dp else minOf(pillWidth(state), 110.dp)
    val words = width - 28.dp - time - 14.dp - if (pill > 0.dp) pill + 8.dp else 0.dp
    Row(GlanceModifier.width(width).height(height).filled(tone.fill, CELL).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Two(clockOf(lesson.startEpochMs), clockOf(lesson.endEpochMs), tone.ink, tone.soft, time, height, size = 13.5f)
        Across(14.dp)
        Two(nameOf(lesson), joined(lesson.room, lesson.teacher), tone.ink, tone.soft, words, height, struck = lesson.isCancelled)
        if (pill > 0.dp) {
            Across(8.dp)
            Pill(state, tone.button, tone.ink, pill)
        }
    }
}
