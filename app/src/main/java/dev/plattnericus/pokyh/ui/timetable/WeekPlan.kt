package dev.plattnericus.pokyh.ui.timetable

import kotlin.math.min
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import dev.plattnericus.pokyh.ui.theme.lessonMarkIcon
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Canvas
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.untis.AbsenceBand
import dev.plattnericus.pokyh.data.untis.AbsenceMark
import dev.plattnericus.pokyh.data.untis.AbsenceMarks
import dev.plattnericus.pokyh.data.untis.DayKind
import dev.plattnericus.pokyh.data.untis.GRID_GUTTER_DP
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.SlotKind
import dev.plattnericus.pokyh.data.untis.TIMETABLE_PERIODS
import dev.plattnericus.pokyh.data.untis.TimetableSlots
import dev.plattnericus.pokyh.data.untis.changes
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.SubjectHues
import dev.plattnericus.pokyh.ui.theme.SubjectTone
import dev.plattnericus.pokyh.ui.theme.statusTone
import dev.plattnericus.pokyh.ui.theme.subjectTone
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus

// A week of the timetable, worked out before it is shown: which lesson lies where and every word
// already set. That takes a slow phone several frames, so it happens beside the drawing and mostly
// before anyone has tapped the tab (WeekAhead). Showing the week is then a single drawing (WeekGrid).

/** The room a week has on the screen, in pixels, and how large its letters are. */
internal data class GridRoom(val width: Int, val height: Int, val density: Float, val fontScale: Float)

/** The little glyphs of a cell's corner, drawn once: as outlines each of them would be worked out anew in every frame of a swipe. */
private object MarkPictures {
    private val drawn = HashMap<Pair<String, Int>, ImageBitmap>()

    fun of(icon: ImageVector, size: Int): ImageBitmap = synchronized(drawn) {
        drawn.getOrPut(icon.name to size) {
            val picture = ImageBitmap(size, size, ImageBitmapConfig.Alpha8)
            val canvas = Canvas(picture)
            canvas.scale(size / icon.viewportWidth, size / icon.viewportHeight)
            for (node in icon.root) if (node is VectorPath) canvas.drawPath(node.pathData.toPath().apply { fillType = node.pathFillType }, Paint())
            picture
        }
    }
}

/** Which week, from which lessons and for which room. The lessons count as the list they came in: comparing them all takes longer than asking. */
@Immutable
internal class WeekAsk(val entries: List<TimetableEntry>, val monday: LocalDate, val room: GridRoom, val lang: Lang, val hues: Int) {
    override fun equals(other: Any?) = other is WeekAsk && other.entries === entries && other.monday == monday && other.room == room && other.lang == lang && other.hues == hues
    override fun hashCode() = (System.identityHashCode(entries) * 31 + monday.hashCode()) * 31 + room.hashCode()
}

internal class PlannedText(val layout: TextLayoutResult, val x: Float, val y: Float)

/** One word group of a lesson; a changed one lies on its [chip]. The subject [leads], the rest is quieter. */
internal class PlannedPart(val layout: TextLayoutResult, val x: Float, val y: Float, val mark: PartMark, val leads: Boolean, val chip: Rect?)

internal class PlannedCell(
    val cell: GridCell,
    val dayNum: Int,
    val rect: Rect,
    /** Its text is taller than itself and ends at its edge. */
    val cut: Boolean,
    val parts: List<PlannedPart>,
    /** WebUntis' icons for its corner, to be drawn in the cell's ink. */
    val marks: List<ImageBitmap>,
    /** A colour that says more than the subject's does; null: the subject's, [hue]. */
    private val status: Color?,
    private val hue: Float,
    val spoken: String,
) {
    val isCancelled get() = cell.isCancelled
    val isExam get() = cell.entry.isExam || cell.kind == SlotKind.EXAM

    /**
     * A status (cancelled/exam/event) outranks the subject, because at grid density the *state* is
     * what you scan for; any other lesson is tinted by its subject, which is what makes a column
     * readable as a pattern of recurring blocks.
     */
    fun tone(isDark: Boolean): SubjectTone = if (status != null) statusTone(status, isDark) else subjectTone(hue, isDark)
}

internal class PlannedDay(val dayNum: Int, val x: Float, val kind: DayKind, val slots: List<MergedSlot>, val cells: List<PlannedCell>, val label: PlannedText, val number: PlannedText, val disc: Offset) {
    /** The lessons that happen, from when to when. */
    val lessons = cells.filterNot { it.isCancelled }.map { it.cell.startMinute to it.cell.endMinute }
}

@Immutable
internal class WeekPlan(
    val width: Int,
    /** From the day names to the room under the last lesson. */
    val height: Int,
    /** Where the lessons begin, under the day names, and how much of the height is theirs. */
    val top: Float,
    val tall: Float,
    val columnWidth: Float,
    /** Half the disc behind today's date. */
    val discRadius: Float,
    /** Where the first column begins. */
    val left: Float,
    val days: List<PlannedDay>,
    val rules: List<Float>,
    val periods: List<PlannedText>,
    val times: List<PlannedText>,
    val absenceLabels: Map<AbsenceMark, TextLayoutResult>,
    private val minMins: Int,
    private val maxMins: Int,
    private val perMinute: Float,
) {
    val cells = days.flatMap { it.cells }

    fun y(minute: Int): Float = top + ((minute - minMins) * perMinute).roundToInt()
    fun shows(minute: Int) = minute in minMins..maxMins
}

/** What of a day the pupil was, or will be, away from. */
internal class PlannedAbsence(val day: PlannedDay, val band: AbsenceBand, val wholeDay: Boolean)

internal fun WeekPlan.absences(absences: List<AbsenceEntry>, todayNum: Int, minute: Int): List<PlannedAbsence> {
    val from = days.first().dayNum
    val to = days.last().dayNum
    val mine = absences.filter { it.startDate <= to && it.endDate >= from }
    if (mine.isEmpty()) return emptyList()
    return days.filter { it.kind == DayKind.NORMAL }.flatMap { day ->
        val bands = AbsenceMarks.bands(mine, day.dayNum, day.lessons, todayNum, minute)
        // A whole day away and excused (or reported in advance): its band gets the pixel
        // scene of a day in bed, as on the web.
        val wholeDay = bands.size == 1 && bands[0].mark != AbsenceMark.ABSENT && day.lessons.isNotEmpty() &&
            bands[0].startMinute <= day.lessons.minOf { it.first } && bands[0].endMinute >= day.lessons.maxOf { it.second }
        bands.map { PlannedAbsence(day, it, wholeDay) }
    }
}

internal object WeekPlans {
    /** What setting text needs of the screen. */
    class Around(val density: Density, val fonts: FontFamily.Resolver, val direction: LayoutDirection)

    private class Kept(val ask: WeekAsk, val plan: WeekPlan)
    private val kept = ArrayDeque<Kept>()

    fun now(ask: WeekAsk): WeekPlan? = synchronized(kept) { kept.firstOrNull { it.ask == ask }?.plan }

    // One after the other: the page and WeekAhead may want the same week at the same time.
    private val making = Mutex()

    suspend fun make(ask: WeekAsk, around: Around): WeekPlan = now(ask) ?: withContext(Work.reading) {
        making.withLock {
            now(ask) ?: plan(ask, around).also { plan ->
                synchronized(kept) {
                    // The same week from older lessons, or for another room, is not asked for again.
                    kept.removeAll { it.ask.monday == ask.monday }
                    kept.addFirst(Kept(ask, plan))
                    while (kept.size > KEEP) kept.removeLast()
                }
            }
        }
    }

    private const val KEEP = 9

    // ── The room, known before the page was ever open ──

    private const val PREFS = "pokyh_grid"
    private fun key(context: Context) = context.resources.configuration.run { "${screenWidthDp}x$screenHeightDp" }
    private var told: GridRoom? = null

    fun tell(context: Context, room: GridRoom) {
        if (told == room) return
        told = room
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(context), "${room.width} ${room.height} ${room.density} ${room.fontScale}").apply()
    }

    /** As the page last had it on this screen; null when it was never open, or the letters changed since. */
    fun lastRoom(context: Context, density: Density): GridRoom? = runCatching {
        val (w, h, d, f) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(context), null)!!.split(" ")
        GridRoom(w.toInt(), h.toInt(), d.toFloat(), f.toFloat()).takeIf { it.density == density.density && it.fontScale == density.fontScale }
    }.getOrNull()
}

/** Breathing room at the very edge of the grid, so the first/last column isn't flush to the screen. */
private val EdgeInset = 6.dp

/** Between the last lesson and the bar below. */
private val FootRoom = PokyhSpacing.lg

/** Below this a cell can't hold even one line of text legibly, so it stops shrinking. */
private val MinCellHeight = 26.dp

/** A cell never shrinks past the point where even a colour block stops registering. */
private val MinCellWidth = 10.dp

/**
 * Below this a cell carries no text.
 *
 * A quarter-column is about 15dp, and `"St.t.Syst."` in 15dp is `"S…"` — a character of noise
 * where the tint, the red ring and the strikethrough have already said "cancelled", and the
 * detail sheet is one tap away. Dropping the text there is what makes the 75/25 split usable
 * instead of just narrow. Half a column (two lessons side by side, about 26dp on a phone) still
 * says what it is, set smaller, as on the web.
 */
private val TextMinCellWidth = 20.dp

/** Below this a cell's text is set tight and a size smaller, and the corner marks go. */
private val RoomyCellWidth = 34.dp

/** The seam between two cells sharing one column. */
private val CellGap = 2.dp

/** From this width of the grid (small tablets, open foldables) there is width to spend: larger letters, more room between days and lessons. */
private const val WIDE_GRID_DP = 560f

/** The height a lesson needs for its subject over teacher and room on one line, and for a line each, at the letters' plain size. */
private const val PAIR_HEIGHT = 32f
private const val LINES_HEIGHT = 42f

/** From here (dp at the letters' own size) a wide cell has the height for its times as well. */
private const val TIME_HEIGHT = 60f

/** How large the letters of a grid of [width] dp may get; 1 on phones (the web's `scale`). */
internal fun lettersAtMost(width: Float): Float =
    if (width < WIDE_GRID_DP) 1f else ((width - GRID_GUTTER_DP) / 6 / 80f).coerceIn(1.3f, 1.6f)

/**
 * How large they are: up to [most], as large as lets a usual lesson of [lesson] dp still hold its
 * subject over teacher and room (the web's `textScale`). [letters]: how much the system enlarges them already.
 */
internal fun letters(most: Float, lesson: Float, letters: Float = 1f): Float =
    if (most <= 1f) 1f else (lesson / (PAIR_HEIGHT * letters.coerceAtLeast(1f))).coerceIn(1f, most)

/** At most so many marks: the corner of a 40dp cell is not a list. The lesson's sheet has them all with their text. */
private const val MaxMarks = 2

internal fun plan(ask: WeekAsk, around: WeekPlans.Around): WeekPlan = with(around.density) {
    val entries = ask.entries
    val t = I18n.s.timetable
    val measurer = TextMeasurer(around.fonts, this, around.direction, cacheSize = 160)
    fun set(text: String, style: TextStyle, width: Int = Constraints.Infinity, fill: Boolean = false, cut: TextOverflow = TextOverflow.Clip) =
        measurer.measure(text, style, overflow = cut, maxLines = 1, constraints = Constraints(minWidth = if (fill) width else 0, maxWidth = width))

    // ── The frame ──
    val most = lettersAtMost(ask.room.width / density)
    val wide = most > 1f
    val gutterW = GRID_GUTTER_DP.dp * min(most, 1.25f)
    val gapW = if (wide) 6.dp * most else 3.dp
    val gutter = gutterW.roundToPx()
    val gap = gapW.roundToPx()
    val inset = EdgeInset.roundToPx()
    val colW = ((ask.room.width / density).dp - gutterW - EdgeInset * 2 - gapW * 5) / 6
    val col = colW.roundToPx().coerceAtLeast(8.dp.roundToPx())
    val left = inset + gutter + gap

    // ── The days' names ──
    val dates = (0 until 6).map { ask.monday.plus(DatePeriod(days = it)) }
    val names = I18n.s.common.weekdaysShort
    val disc = (if (wide) 30.dp else 24.dp).roundToPx()
    val labels = names.take(6).map { set(it.replaceFirstChar(Char::titlecase), if (wide) PokyhType.caption2.copy(fontSize = 14.sp, lineHeight = 17.sp).semibold() else PokyhType.caption2, col) }
    val numbers = dates.map { set("${it.day}", if (wide) PokyhType.caption.copy(fontSize = 15.sp, lineHeight = 18.sp).semibold() else PokyhType.caption.semibold(), disc) }
    val labelTall = labels.maxOf { it.size.height }
    // With width to spend a day's name stands beside its date, so the lessons keep the height.
    val discTop = if (wide) 0 else labelTall + 2.dp.roundToPx()
    val header = discTop + disc + PokyhSpacing.sm.roundToPx()

    // ── The hours ──
    val minMins = entries.minOfOrNull { Fmt.minutes(it.startTime) } ?: TIMETABLE_PERIODS.first().startMinute
    val maxMins = entries.maxOfOrNull { Fmt.minutes(it.endTime) } ?: TIMETABLE_PERIODS.last().endMinute
    // The school day spread over the height there is, as the web's fitted grid, so the whole
    // day shows without scrolling: at least 0.62 dp a minute (a lesson's text still fits),
    // at most 2.4.
    val perMinute = ((ask.room.height - header - FootRoom.toPx()) / density / max(1, maxMins - minMins)).coerceIn(0.62f, 2.4f)
    val tall = ((maxMins - minMins) * perMinute).dp.roundToPx()
    fun y(minute: Int) = ((minute - minMins) * perMinute).dp.roundToPx()

    // ── The letters ──
    // The single lessons say how large they can be: double ones often come as one, and hold them anyway.
    val usual = entries.map { Fmt.minutes(it.endTime) - Fmt.minutes(it.startTime) }.sorted().let { it.getOrNull(it.size / 6) ?: 50 } * perMinute
    // The room above and below a lesson, so two in a row read as two.
    val seamH = if (wide && usual >= 44f) 2.5.dp else 1.dp
    val s = letters(most, usual - 2 * seamH.value, fontScale)
    fun TextStyle.grown(by: Float = s) = if (by == 1f) this else copy(fontSize = fontSize * by, lineHeight = if (lineHeight.isSp) lineHeight * by else lineHeight)

    // **Numbered only when the numbers are this school's.** [TIMETABLE_PERIODS] is one
    // school's bell schedule; on a timetable that doesn't use it, "1./2./3." next to the
    // clock would be confidently wrong. If most lessons don't start on a known period
    // boundary the axis drops the numbers and shows times alone, which is right anywhere.
    val starts = TIMETABLE_PERIODS.mapTo(HashSet()) { it.startMinute }
    val onGrid = entries.count { Fmt.minutes(it.startTime) in starts }
    val periods = if (entries.isNotEmpty() && onGrid * 2 < entries.size) emptyList()
    else TIMETABLE_PERIODS.filter { it.endMinute > minMins && it.startMinute < maxMins }
    // Rules come from the lessons themselves as well as the period table, so a cell edge
    // always lands on a line — whatever times the school actually runs.
    val boundaries = sortedSetOf<Int>().apply {
        periods.forEach { add(it.startMinute); add(it.endMinute) }
        entries.forEach { add(Fmt.minutes(it.startTime)); add(Fmt.minutes(it.endTime)) }
    }.filter { it >= minMins - 2 && it <= maxMins + 2 }
    val axis = gutter - 6.dp.roundToPx()
    val periodTexts = periods.map { p ->
        PlannedText(set("${p.number}.", PokyhType.timeAxisPeriod.copy(textAlign = TextAlign.Center).grown(), axis, fill = true), inset.toFloat(), (header + y((p.startMinute + p.endMinute) / 2) - (9.dp * s).roundToPx()).toFloat())
    }
    // Where two times would sit on each other (lessons a few minutes apart, a short break on a
    // short screen), the later one, where the next lesson starts, stays, as on the web. Every
    // rule is still drawn.
    val shown = mutableListOf<Int>()
    for (m in boundaries) {
        if (shown.isNotEmpty() && (m - shown.last()) * perMinute < 11f * fontScale * s) shown.removeAt(shown.lastIndex)
        shown.add(m)
    }
    val timeTexts = shown.map { PlannedText(set(hhmm(it), PokyhType.timeAxisBoundary.grown(), axis, fill = true), inset.toFloat(), (header + y(it) - (6.dp * s).roundToPx()).toFloat()) }

    // ── The lessons ──
    val hues = SubjectHues.of(entries.map { it.subjectName })
    val nums = dates.map { it.year * 10000 + it.month.number * 100 + it.day }
    val byDay = entries.groupBy { it.date }
    val days = nums.mapIndexed { d, num ->
        val x = left + d * (col + gap)
        val dayEntries = byDay[num].orEmpty()
        val slots = TimetableSlots.buildSlots(dayEntries)
        val kind = TimetableSlots.dayKind(dayEntries, slots, entries.isNotEmpty(), d)
        val cells = if (kind != DayKind.NORMAL) emptyList() else buildGridCells(slots).map { cell ->
            val h = maxOf(MinCellHeight, ((cell.endMinute - cell.startMinute) * perMinute).dp)
            // Both edges are computed from the per-mille span and the gap is taken off the
            // *leading* one, so the trailing lane still ends flush with the column. Taking
            // it off the width instead pushed the 25% lane half a point past the edge.
            val from = colW * cell.start / PerMille + if (cell.start > 0) CellGap else 0.dp
            val to = colW * (cell.start + cell.width) / PerMille
            val w = (to - from).coerceAtLeast(MinCellWidth)
            val seam = seamH.roundToPx()
            val rect = Rect(Offset((x + from.roundToPx()).toFloat(), (header + y(cell.startMinute) + seam).toFloat()), Size(w.roundToPx().toFloat(), (h.roundToPx() - 2 * seam).toFloat()))
            val dense = cell.width < PerMille
            val narrow = w < RoomyCellWidth
            val entry = cell.entry
            val subject = entry.subjectName.ifEmpty { entry.note ?: "—" }
            val parts = mutableListOf<PlannedPart>()
            var cut = false
            if (w >= TextMinCellWidth) {
                // **Subject, then teacher, then room — always, whatever changed.** The three lines mean
                // nothing if they are not in the same place on every cell. Drawn over the whole lesson
                // it replaces, a stand-in's own times come before them.
                // Side by side with another lesson the subject is set a size smaller, so more of it shows.
                val subjectStyle = (if (!narrow && !dense) PokyhType.gridCellSubject
                else PokyhType.gridCellSubject.copy(fontSize = PokyhType.gridCellSubject.fontSize * if (narrow) 0.8f else 0.9f)).grown()
                // With width to spend teacher and room are a little larger beside the subject (the web's roomy cells).
                val quiet = if (wide && !narrow) 1.12f else 1f
                val time = PokyhType.gridCellTime.grown(s * quiet)
                val rest = listOf(
                    (ownTime(cell, t)?.let { listOf(it to PartMark.Plain) } ?: emptyList()) to time,
                    fieldParts(entry.teacherName, entry.addedTeachers, entry.originalTeacher, dense) to time,
                    fieldParts(entry.roomName, entry.addedRooms, entry.originalRoom, dense) to PokyhType.gridCellRoom.grown(s * if (quiet > 1f) 1.05f else 1f),
                ).filter { it.first.isNotEmpty() }
                // Too short for a line each but wide: teacher and room share one, as on the web.
                val inner = (h - seamH * 2).value / fontScale.coerceAtLeast(1f)
                val shared = wide && !narrow && !dense && inner < LINES_HEIGHT * s
                val padH = (if (narrow) 2.dp else if (dense) 3.dp else if (wide) 8.dp else 5.dp).roundToPx()
                val room = rect.width.toInt() - 2 * padH
                val changed = entry.changes().subjectChanged
                // As on the iPad: the subject in full where it fits on its line.
                val full = entry.subjectLong.takeIf { wide && !narrow && !dense && !changed && it.isNotBlank() && set(it, subjectStyle).size.width <= room }
                val lines = mutableListOf(listOf((full ?: subject) to if (changed) PartMark.Added else PartMark.Plain) to subjectStyle)
                lines += when {
                    shared && inner < 23f * s -> emptyList()
                    shared -> {
                        // A little smaller rather than a room cut off in the middle.
                        val both = rest.flatMap { it.first }
                        val style = PokyhType.gridCellTime.copy(fontSize = PokyhType.gridCellTime.fontSize * 8.5f / 7.5f).grown()
                        val broad = both.sumOf { set(it.first, style).size.width } + (6.dp * s).roundToPx() * (both.size - 1)
                        listOf(both to if (broad > room) style.grown((room * 0.96f / broad).coerceAtLeast(0.72f)) else style).filter { it.first.isNotEmpty() }
                    }
                    // With height to spare the time stands under them, unless a stand-in's own already leads.
                    wide && !narrow && !dense && inner > TIME_HEIGHT * s && ownTime(cell, t) == null ->
                        "${hhmm(cell.startMinute)}–${hhmm(cell.endMinute)}".let { if (set(it, time).size.width <= room) rest + (listOf(it to PartMark.Plain) to time) else rest }
                    else -> rest.take(if (h > 60.dp * s) 3 else if (h > 42.dp * s) 2 else if (h > 28.dp * s) 1 else 0)
                }
                // Between two words of one line, and between two lines.
                val wordGap = (if (shared) 6.dp * s else 3.dp).roundToPx()
                val lineGap = (if (wide && !shared) 2.dp else 1.dp).roundToPx()
                val padV = (if (wide && !shared) 4.5.dp else 2.5.dp).roundToPx()
                val end = rect.bottom - padV
                var lineY = rect.top + padV
                for ((words, style) in lines) {
                    if (lineY >= end) break
                    var lineX = rect.left + padH
                    var free = room
                    var lineTall = 0
                    for ((text, mark) in words) {
                        val chipH = if (mark == PartMark.Plain) 0 else 4.dp.roundToPx()
                        val chipV = if (mark == PartMark.Plain) 0 else 1.5.dp.roundToPx()
                        if (free - 2 * chipH <= 0) break
                        val layout = set(text, style, free - 2 * chipH, cut = TextOverflow.Ellipsis)
                        val broad = layout.size.width + 2 * chipH
                        val high = layout.size.height + 2 * chipV
                        val chip = if (mark == PartMark.Plain) null else Rect(Offset(lineX, lineY), Size(broad.toFloat(), high.toFloat()))
                        parts += PlannedPart(layout, lineX + chipH, lineY + chipV, mark, leads = lineY == rect.top + padV, chip)
                        lineX += broad + wordGap
                        free -= broad + wordGap
                        lineTall = max(lineTall, high)
                    }
                    lineY += lineTall
                    if (lineY > end) cut = true
                    lineY += lineGap
                }
            }
            val isCancelled = cell.isCancelled
            val status = when {
                isCancelled -> Brand.danger
                entry.isExam || cell.kind == SlotKind.EXAM -> Brand.warning
                cell.kind == SlotKind.EVENT -> Brand.accentSoft
                entry.subjectName.isEmpty() -> Brand.accent
                else -> null
            }
            val spoken = listOf(
                subject,
                if (cell.actualStart != null && cell.actualEnd != null) "${hhmm(cell.actualStart)}–${hhmm(cell.actualEnd)}" else "",
                entry.teacherName, entry.roomName, if (isCancelled) t.cancelled else "",
            ).filter { it.isNotEmpty() }.joinToString(", ")
            PlannedCell(cell, num, rect, cut, parts, if (narrow) emptyList() else entry.icons.take(MaxMarks).map { MarkPictures.of(lessonMarkIcon(it), (9.dp * s).roundToPx()) }, status, hues[entry.subjectName] ?: 0f, spoken)
        }
        // The middle of the date's disc: under the day's name, or beside it.
        val discX = x + if (wide) (col + labels[d].size.width + 6.dp.roundToPx()) / 2f else col / 2f
        PlannedDay(
            num, x.toFloat(), kind, slots, cells,
            label = PlannedText(labels[d], (discX - if (wide) disc / 2f + 6.dp.toPx() + labels[d].size.width else labels[d].size.width / 2f).roundToInt().toFloat(), if (wide) ((disc - labels[d].size.height) / 2f).roundToInt().toFloat() else 0f),
            number = PlannedText(numbers[d], (discX - numbers[d].size.width / 2f).roundToInt().toFloat(), (discTop + ((disc - numbers[d].size.height) / 2f).roundToInt()).toFloat()),
            disc = Offset(discX, discTop + disc / 2f),
        )
    }

    // The label of an absence is always a single line and never leaves its block: smaller where the column is narrow.
    val labelWidth = col - 4.dp.roundToPx()
    val absenceLabels = AbsenceMark.entries.associateWith { mark ->
        val text = if (colW < 110.dp * s) mark.shortLabel else mark.label
        var size = 13f * s
        var layout: TextLayoutResult
        while (true) {
            layout = set(text, PokyhType.gridCellSubject.copy(fontSize = size.sp, lineHeight = (15f * s).sp, fontWeight = FontWeight.ExtraBold), labelWidth, cut = TextOverflow.Ellipsis)
            if (size <= 6.5f || !(layout.hasVisualOverflow || layout.isLineEllipsized(0))) break
            size -= 0.5f
        }
        layout
    }

    WeekPlan(
        width = ask.room.width, height = header + tall + FootRoom.roundToPx(), top = header.toFloat(), tall = tall.toFloat(),
        columnWidth = col.toFloat(), discRadius = disc / 2f, left = left.toFloat(), days = days, rules = boundaries.map { (header + y(it)).toFloat() },
        periods = periodTexts, times = timeTexts, absenceLabels = absenceLabels,
        minMins = minMins, maxMins = maxMins, perMinute = perMinute * density,
    )
}
