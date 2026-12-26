@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.classroom

import dev.plattnericus.pokyh.core.util.weekRolledOver
import dev.plattnericus.pokyh.core.util.toYyyyMMdd
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.core.util.todayLocalDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import dev.plattnericus.pokyh.core.util.schoolWeekMonday
import dev.plattnericus.pokyh.core.i18n.I18n
import androidx.compose.foundation.layout.ColumnScope
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.components.PokyhSection
import dev.plattnericus.pokyh.ui.classreg.ClassregEntryList
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.toLocalDate
import kotlinx.datetime.isoDayNumber
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.ClassService
import dev.plattnericus.pokyh.data.model.HomeworkItem
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.core.i18n.strings
import kotlinx.datetime.number
import kotlinx.datetime.plus

private val Weekdays: List<String> get() = I18n.s.common.weekdaysShort

/**
 * Klasse — what is ahead for the class, soonest first.
 *
 * The two weeks come first, each with its exams and homework on one line of time: that is what one
 * opens the page for. Then the absences that still want an excuse, the class register's last three
 * months, and the class duties, which hardly ever change.
 *
 * Every part keeps its place even with nothing in it, so the page has the same shape every week and
 * "nothing due" can't be taken for "didn't load". But nothing is said in a line, without a picture:
 * several empty parts under each other are the usual case here, not the exception.
 */
@Composable
fun ClassScreen(
    onNavigateBack: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
    viewModel: ClassViewModel = hiltViewModel(),
) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val klasseName = viewModel.klasseName
    val t = strings().tasks
    val scroll = rememberScrollState()

    PokyhPage(
        topBar = {
            PokyhTopBar(
                title = if (klasseName.isNotEmpty()) t.klasseNamed(klasseName) else t.myClass,
                eyebrow = strings().common.schoolYear(viewModel.schoolYear),
                nav = TopBarNav.Back(onNavigateBack),
            )
        },
    ) { innerPadding ->
        val refreshing by viewModel.pull.refreshing.collectAsStateWithLifecycle()
        PokyhPullRefresh(refreshing, viewModel.pull::down, Modifier.padding(innerPadding)) { Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = PokyhSpacing.screenH)
                .padding(top = PokyhSpacing.sm, bottom = PokyhSpacing.xxxl),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.section)) {
                val monday = remember { schoolWeekMonday() }
                val time = strings().timetable
                // From Saturday evening on the coming week is the first one here: it is named as the timetable names it.
                val rolled = remember { weekRolledOver() }
                val second = monday.plus(7, DateTimeUnit.DAY)
                WeekSection(
                    title = if (rolled) time.nextWeek else time.thisWeek, monday = monday, loading = overview.loading && (overview.thisWeekUnknown || overview.homeworkUnknown),
                    exams = overview.examsThisWeek, examsUnknown = overview.thisWeekUnknown, noExams = if (rolled) t.noExamsNextWeek else t.noExamsThisWeek,
                    homework = overview.homeworkThisWeek, homeworkUnknown = overview.homeworkUnknown, noHomework = if (rolled) t.noHomeworkNextWeek else t.noHomeworkThisWeek,
                    modifier = Modifier.fadeIn(),
                )
                WeekSection(
                    title = if (rolled) strings().mensa.fromDate(strings().common.dayMonth(second.day, second.month.number)) else time.nextWeek, monday = second, loading = overview.loading && (overview.nextWeekUnknown || overview.homeworkUnknown),
                    exams = overview.examsNextWeek, examsUnknown = overview.nextWeekUnknown, noExams = if (rolled) t.noExamsThen else t.noExamsNextWeek,
                    homework = overview.homeworkNextWeek, homeworkUnknown = overview.homeworkUnknown, noHomework = if (rolled) t.noHomeworkThen else t.noHomeworkNextWeek,
                    modifier = Modifier.fadeIn(40),
                )

                PokyhSection(title = t.openAbsences, modifier = Modifier.fadeIn(80), onOpen = { onNavigate(PokyhDestinations.ABSENCES) }) {
                    Listed(overview.openAbsences, overview.loading, overview.absencesUnknown, t.noOpenAbsences) { all ->
                        val shown = all.take(4)
                        Rows(notes = listOfNotNull((all.size - shown.size).takeIf { it > 0 }?.let { t.more(it) })) { shown.forEach { OpenAbsenceRow(it) } }
                    }
                }

                // The Digitales Register keeps neither of these.
                if (!viewModel.isRegister) {
                    PokyhSection(title = t.classreg, modifier = Modifier.fadeIn(120), onOpen = { onNavigate(PokyhDestinations.CLASSREG_EVENTS) }) {
                        Listed(overview.recentEvents, overview.loading, overview.eventsUnknown, t.noClassreg3) { ClassregEntryList(it) }
                    }
                    PokyhSection(title = t.services, modifier = Modifier.fadeIn(160)) {
                        Listed(overview.classServices, overview.loading, overview.servicesUnknown, t.noServices) { services ->
                            Rows { services.forEachIndexed { i, service -> ClassServiceRow(service, i) } }
                        }
                    }
                }
            }
        } }
    }
}

/** "27. Okt. – 31. Okt.": the school week from its Monday, as the web's weekRange. */
private fun weekRange(monday: LocalDate): String {
    val c = I18n.s.common
    val friday = monday.plus(4, DateTimeUnit.DAY)
    return c.dayMonthShort(monday.day, monday.month.number) + " – " + c.dayMonthShort(friday.day, friday.month.number)
}

// ── A week ──────────────────────────────────────────────────────────────────

/** What a day asks for: an exam, or homework that has to be done by then. */
internal sealed interface Due {
    val day: Int

    data class Exam(val exam: TimetableEntry) : Due {
        override val day get() = exam.date
    }

    data class Homework(val homework: HomeworkItem) : Due {
        override val day get() = homework.dueDate
    }
}

/** Both on one line of time. On the same day the homework comes first: it is due before the lessons begin. */
internal fun dueInOrder(exams: List<TimetableEntry>, homework: List<HomeworkItem>): List<Due> =
    (homework.map { Due.Homework(it) } + exams.map { Due.Exam(it) })
        .sortedWith(compareBy({ it.day }, { (it as? Due.Exam)?.exam?.startTime ?: 0 }))

/** One school week: what is due, day by day, and in a line what there is none of. */
@Composable
private fun WeekSection(
    title: String,
    monday: LocalDate,
    loading: Boolean,
    exams: List<TimetableEntry>,
    examsUnknown: Boolean,
    noExams: String,
    homework: List<HomeworkItem>,
    homeworkUnknown: Boolean,
    noHomework: String,
    modifier: Modifier = Modifier,
) {
    val t = strings().tasks
    val due = remember(exams, homework) { dueInOrder(exams, homework) }
    val today = remember { todayLocalDate().toYyyyMMdd() }
    PokyhSection(
        title = title,
        modifier = modifier,
        trailing = { Text(weekRange(monday), style = PokyhType.footnote.semibold().monospacedDigits(), color = PokyhTheme.colors.textTertiary) },
    ) {
        if (loading) return@PokyhSection LoadingLines()
        val notes = when {
            examsUnknown && homeworkUnknown -> listOf(t.offlineNotStored)
            due.isEmpty() && !examsUnknown && !homeworkUnknown -> listOf(t.nothingDue)
            else -> listOfNotNull(
                if (examsUnknown) "${t.exams}: ${t.offlineNotStored}" else noExams.takeIf { exams.isEmpty() },
                if (homeworkUnknown) "${t.homework}: ${t.offlineNotStored}" else noHomework.takeIf { homework.isEmpty() },
            )
        }
        Rows(notes, quiet = due.isNotEmpty()) {
            due.forEach {
                // What is over stays readable, but steps back behind what is still to come.
                Box(if (it.day < today) Modifier.alpha(0.62f) else Modifier) {
                    when (it) {
                        is Due.Exam -> ExamRow(it.exam)
                        is Due.Homework -> HomeworkRow(it.homework)
                    }
                }
            }
        }
    }
}

// ── The pieces ──────────────────────────────────────────────────────────────

/** A part of the page: lines while it loads, what it holds, or in a line that it holds nothing. */
@Composable
private fun <T> Listed(items: List<T>, loading: Boolean, unknown: Boolean, empty: String, content: @Composable (List<T>) -> Unit) = when {
    items.isNotEmpty() -> content(items)
    loading && unknown -> LoadingLines()
    else -> Rows(notes = listOf(if (unknown) strings().tasks.offlineNotStored else empty), quiet = false) {}
}

/** Rows on one card, and under them in a line each what there is to say besides; [quiet] where that is not the main thing. */
@Composable
private fun Rows(notes: List<String> = emptyList(), quiet: Boolean = true, rows: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(PokyhShapes.xl).background(PokyhTheme.colors.card).padding(PokyhSpacing.card),
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        rows()
        val colors = PokyhTheme.colors
        notes.forEach { Text(it, style = if (quiet) PokyhType.footnote else PokyhType.callout, color = if (quiet) colors.textTertiary else colors.textSecondary) }
    }
}

/** While a part loads: about as tall as its first row, so little moves when that comes. */
@Composable
private fun LoadingLines() = Rows {
    Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
        SkeletonBlock(height = 16.dp, width = 180.dp)
        SkeletonBlock(height = 14.dp, width = 120.dp)
    }
}

/** The web's `DayTile`: the weekday over the day of the month, 48dp, in a tone. */
@Composable
private fun DayTile(date: LocalDate, tone: DecorativeTone) {
    Column(
        Modifier.size(48.dp).clip(PokyhShapes.md).background(tone.fill),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            Weekdays[(date.dayOfWeek.isoDayNumber - 1).coerceIn(0, 6)].replace(".", "").uppercase(),
            style = PokyhType.caption2.copy(fontSize = 10.5.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.04.em),
            color = tone.ink,
            modifier = Modifier.alpha(0.8f),
        )
        Spacer(Modifier.height(4.dp))
        Text("${date.day}", style = PokyhType.headline.copy(fontSize = 18.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em), color = tone.ink)
    }
}

// ── Rows ────────────────────────────────────────────────────────────────────

/** An unexcused absence: a blush day tile, the dates, what it was, and "Offen". */
@Composable
private fun OpenAbsenceRow(absence: AbsenceEntry) {
    val colors = PokyhTheme.colors
    val blush = PokyhDecorative.blush(colors.isDark)
    val range = if (absence.startDate != absence.endDate) "${Fmt.dateShort(absence.startDate)} – ${Fmt.dateShort(absence.endDate)}" else Fmt.dateShort(absence.startDate)
    val sub = absence.subjectName?.takeIf { it.isNotEmpty() } ?: absence.reasonName?.takeIf { it.isNotEmpty() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DayTile(absence.startDate.toLocalDate(), blush)
        Column(Modifier.weight(1f)) {
            Text(range, style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold).monospacedDigits(), color = colors.textPrimary)
            if (sub != null) Text(sub, style = PokyhType.callout.copy(fontSize = 13.5.sp), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier.height(28.dp).clip(PokyhShapes.pill).background(blush.fill).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(PokyhIcons.absenceOpen, contentDescription = null, tint = blush.ink, modifier = Modifier.size(14.dp))
            Text(strings().tasks.open, style = PokyhType.caption.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold), color = blush.ink)
        }
    }
}

/** An exam: a butter day tile, the subject, the time and room, its note. */
@Composable
private fun ExamRow(exam: TimetableEntry) {
    val colors = PokyhTheme.colors
    val room = exam.roomName.takeIf { it.isNotEmpty() }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DayTile(exam.date.toLocalDate(), PokyhDecorative.butter(colors.isDark))
        Column(Modifier.weight(1f)) {
            Text(exam.subjectLong.ifEmpty { exam.subjectName.ifEmpty { strings().tasks.exam } }, style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Text(
                "${strings().tasks.exam} · ${Fmt.time(exam.startTime)} – ${Fmt.time(exam.endTime)}" + (if (room != null) " · $room" else ""),
                style = PokyhType.callout.copy(fontSize = 13.5.sp).monospacedDigits(),
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
            exam.examDescription?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = PokyhType.callout.copy(fontSize = 13.5.sp), color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** A class duty: the holder's initials in a circle (periwinkle and sage by turns), the name, the duty. */
@Composable
private fun ClassServiceRow(service: ClassService, index: Int) {
    val colors = PokyhTheme.colors
    val tone = if (index % 2 == 1) PokyhDecorative.sage(colors.isDark) else PokyhDecorative.periwinkle(colors.isDark)
    val name = service.personName.ifEmpty { "-" }
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(44.dp).clip(PokyhShapes.pill).background(tone.fill), contentAlignment = Alignment.Center) {
            Text(initials, style = PokyhType.callout.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = tone.ink)
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (service.duty.isNotEmpty()) Text(service.duty, style = PokyhType.callout.copy(fontSize = 13.5.sp), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Homework: a sage day tile for when it is due, the subject, the task. */
@Composable
private fun HomeworkRow(homework: HomeworkItem) {
    val colors = PokyhTheme.colors
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DayTile(homework.dueDate.toLocalDate(), PokyhDecorative.sage(colors.isDark))
        Column(Modifier.weight(1f)) {
            Text(homework.subject.ifEmpty { "-" }, style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Text(strings().register.homework, style = PokyhType.callout.copy(fontSize = 13.5.sp), color = colors.textSecondary, modifier = Modifier.padding(top = 2.dp))
            if (homework.text.isNotEmpty()) {
                Text(homework.text, style = PokyhType.callout.copy(fontSize = 13.5.sp), color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
