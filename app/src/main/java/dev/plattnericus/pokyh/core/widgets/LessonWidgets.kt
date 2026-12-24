package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.mensa.MensaSchedule
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.subjectColor
import java.time.LocalDate

// ── Next lesson ─────────────────────────────────────────────────────────────

/** The lesson that counts now, large, with what follows it when there is room. */
class NextLessonWidget : PokyhWidget<TimetableSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTimetable()
    override fun ownerOf(data: TimetableSnapshot) = data.owner

    @Composable
    override fun Content(data: TimetableSnapshot, now: Long) {
        val size = LocalSize.current
        val lesson = WidgetRules.nextUp(data, now)
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.periwinkle, PokyhDestinations.TIMETABLE)
        if (lesson == null) return Quiet(I18n.s.system.widgetNoMore, Tones.periwinkle, PokyhDestinations.TIMETABLE, data.owner, Poses.happy, shades = true)
        val after = WidgetRules.after(data, lesson)
        val tone = toneOf(lesson)
        Tile(tone, PokyhDestinations.TIMETABLE, data.owner, padding = 0.dp) {
            when (room()) {
                Room.Strip -> LessonStrip(lesson, now, tone, size.width)
                Room.Small -> LessonHero(lesson, now, tone, size)
                Room.Wide -> if (after.isEmpty()) LessonHero(lesson, now, tone, size) else {
                    val side = size.width * 0.46f
                    Row(GlanceModifier.fillMaxSize()) {
                        Box(GlanceModifier.width(size.width - side).fillMaxHeight()) { LessonHero(lesson, now, tone, DpSize(size.width - side, size.height)) }
                        Box(GlanceModifier.width(side).fillMaxHeight().padding(top = 8.dp, end = 8.dp, bottom = 8.dp)) { Following(after, tone, side - 8.dp, size.height - 16.dp) }
                    }
                }
                Room.Tall, Room.Large -> if (after.isEmpty()) LessonHero(lesson, now, tone, size) else {
                    val top = (size.height * 0.5f).coerceIn(136.dp, 190.dp)
                    Column(GlanceModifier.fillMaxSize()) {
                        Box(GlanceModifier.fillMaxWidth().height(top)) { LessonHero(lesson, now, tone, DpSize(size.width, top)) }
                        Box(GlanceModifier.fillMaxWidth().height(size.height - top).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) { Following(after, tone, size.width - 16.dp, size.height - top - 8.dp) }
                    }
                }
            }
        }
    }
}

class NextLessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonWidget()
}

internal fun toneOf(lesson: LessonSnapshot): Tone = if (lesson.isExam) Tones.butter else Tones.periwinkle

/** "Mathematik" when that is short enough to be read at a glance, "M" otherwise. */
internal fun nameOf(lesson: LessonSnapshot, longest: Int = 26): String =
    lesson.longName.takeIf { it.isNotBlank() && it.length <= longest } ?: lesson.subject.ifEmpty { I18n.s.system.widgetEvent }

/** "Jetzt", "Als Nächstes", or the day when it is not today. */
internal fun statusOf(lesson: LessonSnapshot, now: Long): String = when {
    lesson.startEpochMs <= now -> I18n.s.widget.now
    WidgetRules.sameDay(lesson.startEpochMs, now) -> I18n.s.widget.next
    else -> dayLabel(WidgetRules.dayOf(lesson.startEpochMs))
}

internal fun dayLabel(day: LocalDate): String = MensaSchedule.label(kotlinx.datetime.LocalDate(day.year, day.monthValue, day.dayOfMonth), short = true)

internal fun poseOf(lesson: LessonSnapshot, now: Long) = when {
    lesson.isExam -> Poses.nervous
    lesson.startEpochMs <= now -> Poses.calm
    WidgetRules.sameDay(lesson.startEpochMs, now) -> Poses.wave
    else -> Poses.happy
}

private fun place(lesson: LessonSnapshot) = listOf(lesson.room, lesson.teacher).filter { it.isNotEmpty() }.joinToString(" · ")

/** The lesson over a whole tile (or its part): when on top, its name large, times and room below, the mascot on the ground. */
@Composable
internal fun LessonHero(lesson: LessonSnapshot, now: Long, tone: Tone, size: DpSize) {
    val pad = if (size.height < 130.dp) 12.dp else PAD
    val figure = minOf(size.width * 0.4f, size.height * 0.42f, 104.dp)
    val inner = size.width - pad * 2
    // The last two lines stand beside the mascot.
    val beside = inner - figure + 4.dp
    val tight = size.height < 132.dp
    Box(GlanceModifier.fillMaxSize()) {
        Box(GlanceModifier.fillMaxSize().padding(end = 8.dp), contentAlignment = Alignment.BottomEnd) {
            Mascot(poseOf(lesson, now), figure, shades = !lesson.isExam && !WidgetRules.sameDay(lesson.startEpochMs, now))
        }
        Column(GlanceModifier.fillMaxSize().padding(pad)) {
            Pill(if (lesson.isExam) "${statusOf(lesson, now)} · ${I18n.s.timetable.exam}" else statusOf(lesson, now), tone, width = inner)
            Gap(if (tight) 5.dp else 9.dp)
            val sizes = when {
                tight -> listOf(20f, 17f, 15f)
                size.width > 230.dp -> listOf(30f, 26f, 22f, 19f)
                else -> listOf(26f, 23f, 20f, 18f, 16f)
            }
            SayFitting(nameOf(lesson), sizes, tone.ink, 800, inner, lines = if (size.height < 150.dp) 1 else 2)
            Spacer(GlanceModifier.defaultWeight())
            Say("${clockOf(lesson.startEpochMs)} – ${clockOf(lesson.endEpochMs)}", if (size.width > 230.dp) 15f else 13f, tone.ink, 700, beside)
            Gap(1.dp)
            Say(place(lesson), 12f, tone.soft, 600, beside)
        }
    }
}

@Composable
private fun LessonStrip(lesson: LessonSnapshot, now: Long, tone: Tone, width: Dp) {
    val figure = if (width > 150.dp) 46.dp else 0.dp
    val status = statusOf(lesson, now)
    val pill = if (width > 250.dp) minOf(widthOf(status, 11.5f, 700) + 20.dp, 110.dp) else 0.dp
    Row(GlanceModifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (figure > 0.dp) {
            Mascot(poseOf(lesson, now), figure)
            Across(10.dp)
        }
        val words = width - 24.dp - (if (figure > 0.dp) figure + 10.dp else 0.dp) - (if (pill > 0.dp) pill + 8.dp else 0.dp)
        Column(GlanceModifier.width(words)) {
            Say(nameOf(lesson, 18), 17f, tone.ink, 800, words)
            Gap(1.dp)
            Say(listOf(clockOf(lesson.startEpochMs), lesson.room).filter { it.isNotEmpty() }.joinToString(" · "), 12.5f, tone.soft, 600, words)
        }
        if (pill > 0.dp) {
            Across(8.dp)
            Pill(status, tone, width = pill)
        }
    }
}

/** What comes after the large one, on a lighter field. */
@Composable
internal fun Following(lessons: List<LessonSnapshot>, tone: Tone, width: Dp, height: Dp) {
    Panel(modifier = GlanceModifier.width(width).height(height)) {
        val row = 30.dp
        val most = ((height - 12.dp).value / row.value).toInt()
        Stack(lessons, most, 0.dp) { lesson -> Box(GlanceModifier.fillMaxWidth().height(row), contentAlignment = Alignment.CenterStart) { ShortLesson(lesson, tone, width - 20.dp) } }
    }
}

/** One line: when, the subject's colour, what. */
@Composable
private fun ShortLesson(lesson: LessonSnapshot, tone: Tone, width: Dp) {
    val time = 36.dp
    Row(GlanceModifier.width(width), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(time)) { Say(clockOf(lesson.startEpochMs), 11.5f, tone.soft, 700, time) }
        Bar(lesson, 18.dp)
        Across(8.dp)
        Say(nameOf(lesson, 14), 13f, if (lesson.isCancelled) tone.soft else tone.ink, 700, width - time - 12.dp - (if (lesson.isExam) 20.dp else 0.dp), struck = lesson.isCancelled)
        if (lesson.isExam) {
            Across(5.dp)
            Glyph(PokyhIcons.exam, tone.ink, 14.dp, says = I18n.s.timetable.exam)
        }
    }
}

@Composable
private fun Bar(lesson: LessonSnapshot, height: Dp) {
    val hue = if (lesson.isCancelled) Tones.paper.soft.alpha(0.4f) else same(subjectColor(lesson.subject))
    Box(GlanceModifier.width(4.dp).height(height).filled(hue, 2.dp)) {}
}

// ── Today ───────────────────────────────────────────────────────────────────

/** The day's lessons as a list to scroll; once they are over, the next school day's. */
class TodayWidget : PokyhWidget<TimetableSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readTimetable()
    override fun ownerOf(data: TimetableSnapshot) = data.owner

    @Composable
    override fun Content(data: TimetableSnapshot, now: Long) {
        val size = LocalSize.current
        val t = I18n.s.widget
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.paper, PokyhDestinations.TIMETABLE)
        val day = WidgetRules.schoolDay(data, now) ?: return Quiet(I18n.s.system.widgetNoMore, Tones.paper, PokyhDestinations.TIMETABLE, data.owner, Poses.happy, shades = true)
        val tone = Tones.paper
        val title = if (WidgetRules.sameDay(day.lessons.first().startEpochMs, now)) t.today else dayLabel(day.date)
        if (room() == Room.Strip) return Tile(tone, PokyhDestinations.TIMETABLE, data.owner, padding = 8.dp) { DayStrip(day.lessons, now, size.width - 16.dp, size.height - 16.dp) }
        val compact = size.width < 230.dp
        val figure = if (compact) 40.dp else 54.dp
        Tile(tone, PokyhDestinations.TIMETABLE, data.owner, padding = 8.dp) {
            Column(GlanceModifier.fillMaxSize()) {
                // The mascot sits on the list.
                Row(GlanceModifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Column(GlanceModifier.defaultWeight().padding(top = 6.dp, bottom = 7.dp)) {
                        SayFitting(title, listOf(21f, 18f, 16f), tone.ink, 800, size.width - 40.dp - figure)
                        if (!compact) Say(dates(day.date), 12f, tone.soft, 600, size.width - 40.dp - figure)
                    }
                    Mascot(if (day.lessons.any { it.isExam && !it.isCancelled }) Poses.nervous else Poses.calm, figure)
                }
                Box(GlanceModifier.fillMaxWidth().defaultWeight().filled(Tones.sheet, 18.dp).padding(horizontal = 6.dp, vertical = 4.dp)) {
                    LazyColumn(GlanceModifier.fillMaxSize()) {
                        items(day.lessons.take(MOST), itemId = { it.id.toLong() * 31 + it.startEpochMs / 60_000 }) { lesson ->
                            Box(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp).opens(PokyhDestinations.TIMETABLE, data.owner)) {
                                DayLesson(lesson, running = lesson.startEpochMs <= now && !lesson.isCancelled, size.width - 28.dp, compact)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun dates(day: LocalDate): String = I18n.s.common.let { "${it.weekdays[day.dayOfWeek.value - 1]}, ${it.dayMonth(day.dayOfMonth, day.monthValue)}" }

    private companion object {
        const val MOST = 12
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

@Composable
private fun DayLesson(lesson: LessonSnapshot, running: Boolean, width: Dp, compact: Boolean) {
    val tone = if (running) Tones.periwinkle else Tones.paper
    val field = GlanceModifier.fillMaxWidth().let { if (running) it.filled(tone.fill, 14.dp) else it }
    val time = if (compact) 36.dp else 42.dp
    val badge = when {
        lesson.isCancelled && !compact -> I18n.s.home.cancelled to Tones.blush
        lesson.isExam && !compact -> I18n.s.timetable.exam to Tones.butter
        running && !compact -> I18n.s.widget.now to null
        else -> null
    }
    val end = badge?.let { minOf(widthOf(it.first, 11.5f, 700) + 20.dp, 96.dp) } ?: 0.dp
    val words = width - 16.dp - time - 14.dp - (if (end > 0.dp) end + 6.dp else 0.dp)
    Row(field.padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.width(time)) {
            Say(clockOf(lesson.startEpochMs), if (compact) 11.5f else 12.5f, if (lesson.isCancelled) tone.soft else tone.ink, 700, time)
            if (!compact) Say(clockOf(lesson.endEpochMs), 11f, tone.soft, 500, time)
        }
        Bar(lesson, if (compact) 18.dp else 32.dp)
        Across(10.dp)
        Column(GlanceModifier.width(words)) {
            Say(nameOf(lesson, if (compact) 14 else 24), if (compact) 13f else 14.5f, if (lesson.isCancelled) tone.soft else tone.ink, 700, words, struck = lesson.isCancelled)
            if (!compact) Say(place(lesson), 11.5f, tone.soft, 500, words)
        }
        if (badge != null) {
            Across(6.dp)
            Pill(badge.first, badge.second ?: tone, fill = badge.second?.fill ?: Tones.veil, width = end)
        }
    }
}

/** The day in one row: a coloured field per lesson. */
@Composable
private fun DayStrip(lessons: List<LessonSnapshot>, now: Long, width: Dp, height: Dp) {
    val count = ((width.value + 6) / 78).toInt().coerceIn(1, minOf(5, lessons.size))
    val each = (width - 6.dp * (count - 1)) / count
    Row(GlanceModifier.fillMaxSize()) {
        lessons.take(count).forEachIndexed { i, lesson ->
            if (i > 0) Across(6.dp)
            val running = lesson.startEpochMs <= now && !lesson.isCancelled
            val tone = if (lesson.isExam) Tones.butter else if (running) Tones.periwinkle else Tones.paper
            Row(
                GlanceModifier.width(each).height(height).filled(if (tone === Tones.paper) Tones.sheet else tone.fill, 16.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Bar(lesson, 26.dp)
                Across(6.dp)
                Column {
                    Say(clockOf(lesson.startEpochMs), 11f, tone.soft, 600, each - 26.dp)
                    Say(lesson.subject.ifEmpty { I18n.s.system.widgetEvent }, 13.5f, tone.ink, 800, each - 26.dp, struck = lesson.isCancelled)
                }
            }
        }
    }
}
