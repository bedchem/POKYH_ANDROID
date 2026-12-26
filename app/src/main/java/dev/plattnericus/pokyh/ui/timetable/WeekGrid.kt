package dev.plattnericus.pokyh.ui.timetable

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import dev.plattnericus.pokyh.core.calm.Calm
import android.content.Context
import android.content.res.Configuration
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.untis.AbsenceMark
import dev.plattnericus.pokyh.data.untis.DayKind
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import dev.plattnericus.pokyh.ui.components.SpecialDayCard
import dev.plattnericus.pokyh.ui.components.SpecialDaySpec
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.pixel.holidaySprite
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhColors
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhRadius
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PressDown
import dev.plattnericus.pokyh.ui.theme.PressUp
import dev.plattnericus.pokyh.ui.theme.pressScrim
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The week grid — six day columns (Mo–Sa) against a time axis built from the week's own lesson
 * times.
 *
 * **The look is Untis Mobile's, in POKYH's pastels.** A lesson is one soft tinted block and
 * nothing else — no outline, no stripe, no divider. The tint *is* the subject, and it does the
 * job a stripe was doing twice over; at six columns wide a 3dp bar on every cell added a visual
 * comb down the page and took width from text that had none to spare.
 *
 * With nothing else drawing edges, an outline is free to mean something, and does:
 *
 *  - **danger** — cancelled. The text is struck through as well.
 *  - **warning** — an exam.
 *
 * A substitution (stand-in teacher, swapped subject, different room) is not outlined: the field
 * that changed is drawn as a filled chip, and the chip already says it — see [drawPart].
 *
 * Whatever else WebUntis attaches to a period — homework, a note, an exam, a file — arrives as
 * its `icons` array and is drawn in the cell's corner. The corner is the one part of a lesson
 * block that is reliably empty (the room sits bottom-*left*), and it is where Untis Mobile puts
 * the same information.
 *
 * **One drawing, not a box per lesson.** A week is some 250 pieces of text and colour, and three
 * weeks stand side by side: as pieces of a layout they took a slow phone several frames each, in
 * the middle of the page sliding in. So where everything lies and every word is worked out before
 * ([WeekPlan]), and this only draws it, in a layer that keeps what it drew.
 */
@Composable
internal fun WeekGrid(
    plan: WeekPlan,
    now: State<SchoolNow>,
    onTap: (MergedSlot) -> Unit,
    /** Whether somebody needs the lessons one by one: to hear them, or to go through them with keys. */
    apart: Boolean,
    modifier: Modifier = Modifier,
    /** The student's Abwesenheiten — drawn as grey bands over the lessons they cover. */
    absences: List<AbsenceEntry> = emptyList(),
    /** What a week without school shows instead of its days: on one panel beside the times, as on the web. */
    empty: (@Composable () -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val scope = rememberCoroutineScope()
    val press = remember(plan, scope) { CellPress(scope) }
    val tapped by rememberUpdatedState(onTap)
    val away = if (empty != null) emptyList() else remember(plan, absences, now.value) { plan.absences(absences, now.value.day, now.value.minute) }
    val density = LocalDensity.current
    Box(modifier.verticalScroll(rememberScrollState())) {
        Box(with(density) { Modifier.size(plan.width.toDp(), plan.height.toDp()) }) {
            Spacer(
                Modifier.fillMaxSize()
                    .pointerInput(plan) {
                        detectTapGestures(
                            onPress = { at ->
                                val cell = plan.cellAt(at) ?: return@detectTapGestures
                                // It may still become a scroll or a swipe.
                                val wait = scope.launch { delay(TAP_WAIT_MS); press.down(cell) }
                                val released = tryAwaitRelease()
                                if (wait.isActive) {
                                    wait.cancel()
                                    if (released) press.down(cell) else return@detectTapGestures
                                }
                                if (released) press.up() else press.cancel()
                            },
                            onTap = { at -> plan.cellAt(at)?.let { tapped(it.cell.slot) } },
                        )
                    }
                    .graphicsLayer {}
                    .drawWithCache {
                        val at = now.value
                        val looks = if (empty != null) emptyList() else plan.looks(colors, at)
                        onDrawBehind { drawWeek(plan, looks, colors, at.day, rules = empty == null) }
                    },
            )
            // The lesson darkens where it stands, it never moves in its grid.
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val cell = press.cell ?: return@drawBehind
                    val r = min(PokyhRadius.xs.toPx(), cell.rect.minDimension / 2)
                    drawRoundRect(colors.pressScrim(press.amount.value), cell.rect.topLeft, cell.rect.size, CornerRadius(r))
                },
            )
            if (empty != null) {
                Box(
                    Modifier.at(Rect(plan.left, plan.top, plan.days.last().x + plan.columnWidth, plan.top + plan.tall), density)
                        .clip(PokyhShapes.xl).background(PokyhDecorative.periwinkle(colors.isDark).fill),
                    contentAlignment = Alignment.Center,
                ) { empty() }
                return@Box
            }
            for (day in plan.days) if (day.kind != DayKind.NORMAL && day.kind != DayKind.WEEKEND) SpecialDay(plan, day, density, onTap)
            if (away.isNotEmpty()) Absences(plan, away, density)
            NowLine(plan, now)
            if (apart) Apart(plan, away, density) { tapped(it) }
        }
    }
}

private fun WeekPlan.looks(colors: PokyhColors, at: SchoolNow) =
    cells.map { it.look(colors.isDark, past = it.dayNum < at.day || (it.dayNum == at.day && it.cell.endMinute <= at.minute)) }

private fun DrawScope.drawWeek(plan: WeekPlan, looks: List<CellLook>, colors: PokyhColors, today: Int, rules: Boolean) {
    drawFrame(plan, colors, today, rules)
    for (i in looks.indices) drawCell(plan.cells[i], looks[i])
}

/**
 * Draws the week once where nobody sees it. The first time a phone's graphics draw a letter in a size, or
 * a kind of shape, they prepare it, and a week is full of small letters: that took the first frames of the
 * tab sliding in.
 *
 * Now a few lessons at a time go along with ordinary frames while nothing moves, too faint to be seen.
 * Not into a picture of its own: whoever asks for one waits for it, and the whole screen with them.
 */
@Composable
internal fun DrawnAhead(plan: WeekPlan?) {
    if (plan == null) return
    val colors = PokyhTheme.colors
    val looks = remember(plan, colors) { plan.looks(colors, SchoolNow(0, 0)) }
    val at = remember { mutableIntStateOf(-1) }
    var done by remember { mutableStateOf(false) }
    if (done) return
    LaunchedEffect(Unit) {
        for (i in 0..looks.size step AHEAD) {
            Calm.awaitLong(120)
            at.intValue = i
            withFrameNanos {}
        }
        done = true
    }
    Spacer(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1.5f / 255; compositingStrategy = CompositingStrategy.ModulateAlpha }
            .drawBehind {
                val from = at.intValue
                if (from == 0) drawFrame(plan, colors, today = 0, rules = true)
                if (from >= 0) for (i in from until minOf(from + AHEAD, looks.size)) drawCell(plan.cells[i], looks[i])
            },
    )
}

/** How many lessons go along with one frame. */
private const val AHEAD = 3

/** What a day of the school's clock is at: its date (yyyyMMdd) and the minutes since midnight. */
@Immutable
internal data class SchoolNow(val day: Int, val minute: Int)

/**
 * The time on the school's clock (the zone the lesson times are in), re-read every 30 seconds —
 * shared by the now-line and the greying-out of finished lessons so both move together.
 */
@Composable
internal fun rememberSchoolNow(day: () -> Int): State<SchoolNow> {
    fun read() = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).let { SchoolNow(day(), it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE)) }
    val now = remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now.value = read()
        }
    }
    return now
}

/** Whether a screen reader or a keyboard goes through the page: the drawn lessons are then also there one by one. */
@Composable
internal fun rememberApart(): Boolean {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager }
    var on by remember { mutableStateOf(manager?.isEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.AccessibilityStateChangeListener { on = it }
        manager?.addAccessibilityStateChangeListener(listener)
        onDispose { manager?.removeAccessibilityStateChangeListener(listener) }
    }
    return on || LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
}

private fun Modifier.at(rect: Rect, density: Density): Modifier = with(density) {
    offset { IntOffset(rect.left.toInt(), rect.top.toInt()) }.size(rect.width.toDp(), rect.height.toDp())
}

private fun WeekPlan.cellAt(at: Offset): PlannedCell? = cells.lastOrNull { it.rect.contains(at) }

// ── Pressing ────────────────────────────────────────────────────────────────

/** As long as Android waits to see whether a finger that comes down is going to scroll. */
private const val TAP_WAIT_MS = 64L

/** The one lesson under the finger, as [dev.plattnericus.pokyh.ui.theme.PressNode] does it for everything else. */
private class CellPress(private val scope: CoroutineScope) {
    var cell by mutableStateOf<PlannedCell?>(null)
        private set
    val amount = Animatable(0f)
    private var moving: Job? = null

    fun down(on: PlannedCell) {
        moving?.cancel()
        moving = scope.launch {
            if (cell !== on) amount.snapTo(0f)
            cell = on
            amount.animateTo(1f, PressDown)
        }
    }

    /** The shortest tap still goes all the way down before it comes back up. */
    fun up() = back { it?.join() }
    fun cancel() = back { it?.cancel() }

    private fun back(before: suspend (Job?) -> Unit) {
        val down = moving
        moving = scope.launch {
            before(down)
            amount.animateTo(0f, PressUp)
            cell = null
        }
    }
}

// ── The frame: days, hours, rules ───────────────────────────────────────────

/**
 * Weekday + date per column; today's date is an accent-filled disc, which is the only fill in the
 * header, and today is marked nowhere else: a tinted wash behind the whole column sat *under* the
 * pastel cells, so every lesson on today read as a slightly different colour from the same lesson
 * on any other day, which is exactly the comparison the grid exists to support.
 *
 * Beside the columns the boundary clock times at their exact y, and the period number centred in
 * the band between them — the reading order Untis uses ("07:50 / 1. / 08:40"). The number is the
 * larger of the two and the time the quieter, because the number is what you count along and the
 * time is a check.
 */
private fun DrawScope.drawFrame(plan: WeekPlan, colors: PokyhColors, today: Int, rules: Boolean) {
    for (day in plan.days) {
        val isToday = day.dayNum == today
        drawText(day.label.layout, if (isToday) colors.accentText else colors.textTertiary, Offset(day.label.x, day.label.y))
        if (isToday) drawCircle(Brand.accent, plan.discRadius, day.disc)
        drawText(day.number.layout, if (isToday) Brand.onAccent else colors.textPrimary, Offset(day.number.x, day.number.y))
    }
    for (p in plan.periods) drawText(p.layout, colors.textSecondary, Offset(p.x, p.y))
    for (t in plan.times) drawText(t.layout, colors.textTertiary, Offset(t.x, t.y))
    if (rules) {
        val line = Size(plan.columnWidth, 1.dp.roundToPx().toFloat())
        for (day in plan.days) for (y in plan.rules) drawRect(colors.line, Offset(day.x, y), line)
    }
}

/**
 * Where "now" is on this week's grid — the web timetable's current-time line, without its time
 * label: a faint rule across the whole week, and a stronger one on today's column.
 *
 * Only drawn while the school day is on the grid (between the first lesson's start and the last
 * one's end); before and after school there is no "where am I" to answer.
 */
@Composable
private fun NowLine(plan: WeekPlan, now: State<SchoolNow>) {
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val (today, minute) = now.value
            val day = plan.days.firstOrNull { it.dayNum == today } ?: return@drawBehind
            if (!plan.shows(minute)) return@drawBehind
            val thick = 1.5.dp.toPx()
            val y = plan.y(minute) - thick / 2
            drawRect(Brand.accent.copy(alpha = 0.35f), Offset(plan.left, y), Size(plan.days.last().x + plan.columnWidth - plan.left, thick))
            drawRect(Brand.accent.copy(alpha = 0.9f), Offset(day.x, y), Size(plan.columnWidth, thick))
        },
    )
}

// ── Lessons ─────────────────────────────────────────────────────────────────

/** A lesson's colours in the theme it is shown in. */
private class CellLook(val fill: Color, val ink: Color, val outline: Color?, val added: Color, val removed: Color, val onChip: Color)

/**
 * **A cancelled lesson is ringed in red, an exam in yellow — a changed one is not ringed at all.**
 * A different room or a stand-in teacher already gets its badge on the field itself, which says
 * *what* changed; a ring on top of that was noise. Both rings are drawn heavily enough to survive a
 * quarter-width cell. Finished lessons ([past]: earlier days, or today once their end has passed)
 * step back so the rest of the day stands out.
 */
private fun PlannedCell.look(isDark: Boolean, past: Boolean): CellLook {
    fun shade(c: Color) = if (past) c.finished(isDark) else c
    val tone = tone(isDark)
    return CellLook(
        fill = shade(tone.fill),
        ink = shade(tone.ink),
        outline = when {
            isCancelled -> shade(Brand.danger.copy(alpha = if (isDark) 0.85f else 0.60f))
            isExam -> shade(Brand.warning.copy(alpha = if (isDark) 0.95f else 0.80f))
            else -> null
        },
        added = shade(Brand.accent), removed = shade(Brand.danger), onChip = shade(Brand.onAccent),
    )
}

/**
 * A colour of a finished lesson (the web's `.cellPast`): a hint of its hue goes, then a cool gray is
 * multiplied into it, in dark half of black laid on. Each subject stays recognisable and nothing of
 * the page shines through. Worked out per colour instead of blended over the cell while drawing.
 */
private fun Color.finished(isDark: Boolean): Color {
    val gray = 0.3f * red + 0.59f * green + 0.11f * blue
    fun quiet(c: Float, by: Float) = ((c + (gray - c) * 0.35f) * by).coerceIn(0f, 1f)
    return if (isDark) Color(quiet(red, 0.5f), quiet(green, 0.5f), quiet(blue, 0.5f), alpha)
    else Color(quiet(red, 196 / 255f), quiet(green, 202 / 255f), quiet(blue, 212 / 255f), alpha)
}

private fun DrawScope.drawCell(cell: PlannedCell, look: CellLook) {
    drawPlate(cell.rect, look.fill, look.outline)
    if (cell.cut) clipRect(cell.rect.left, cell.rect.top, cell.rect.right, cell.rect.bottom - 2.5.dp.toPx()) { drawWords(cell, look) } else drawWords(cell, look)
    var x = cell.rect.right - 2.dp.toPx()
    for (mark in cell.marks.asReversed()) {
        x -= mark.width
        drawImage(mark, Offset(x, cell.rect.bottom - 2.dp.toPx() - mark.height), alpha = 0.72f, colorFilter = ColorFilter.tint(look.ink))
        x -= 1.dp.toPx()
    }
}

/** A block with its corners round and, if it has one, its outline inside the edge. */
private fun DrawScope.drawPlate(rect: Rect, fill: Color, outline: Color?) {
    val r = min(PokyhRadius.xs.toPx(), rect.minDimension / 2)
    drawRoundRect(fill, rect.topLeft, rect.size, CornerRadius(r))
    if (outline == null) return
    val line = min(ceil(1.5.dp.toPx()), ceil(rect.minDimension / 2))
    drawRoundRect(outline, rect.topLeft + Offset(line / 2, line / 2), Size(rect.width - line, rect.height - line), CornerRadius(maxOf(0f, r - line / 2)), Stroke(line))
}

private fun DrawScope.drawWords(cell: PlannedCell, look: CellLook) {
    for (part in cell.parts) drawPart(part, look, struck = cell.isCancelled)
}

/**
 * One part of a line. One that *changed* is drawn as a filled chip rather than plain text —
 * Untis Mobile's convention, and the fastest read there is of "this lesson is in a different room
 * today". Parts are chipped individually, so a lesson that gained a second room highlights the
 * room it gained and leaves the one it always had alone.
 *
 * The chip is a **solid [Brand.accent] with white on it in both themes**, and that is the point:
 * every other mark in the grid is a soft tint of the subject, so the one saturated block on the
 * page is unmistakably the thing that changed. Tinting it from the cell's own palette was the
 * obvious alternative and it disappeared — a highlight the same colour family as its background
 * is not a highlight. White clears 4.5:1 on this indigo, so the smallest type in the app is
 * still legible on it.
 */
private fun DrawScope.drawPart(part: PlannedPart, look: CellLook, struck: Boolean) {
    val at = Offset(part.x, part.y)
    if (part.chip == null) {
        drawText(part.layout, if (part.leads) look.ink else look.ink.copy(alpha = 0.78f), at, textDecoration = if (struck) TextDecoration.LineThrough else TextDecoration.None)
        return
    }
    drawRoundRect(if (part.mark == PartMark.Added) look.added else look.removed, part.chip.topLeft, part.chip.size, CornerRadius(4.dp.toPx()))
    // A dropped name keeps its strikethrough *on* the badge: the badge says the roster changed, the
    // rule says this is the name that left.
    drawText(part.layout, look.onChip, at, textDecoration = if (part.mark == PartMark.Removed) TextDecoration.LineThrough else TextDecoration.None)
}

// ── What lies over them ─────────────────────────────────────────────────────

/**
 * A day that is something as a whole (a holiday, a day cancelled outright). An **empty Saturday
 * draws nothing at all** — no card, no label: captioning it "Wochenende / Frei" spent a sixth of
 * the grid's width telling you something the empty column already said.
 */
@Composable
private fun SpecialDay(plan: WeekPlan, day: PlannedDay, density: Density, onTap: (MergedSlot) -> Unit) {
    val gap = with(density) { 2.dp.toPx() }
    SpecialDayCard(
        spec = specialDaySpecFor(day.kind, month = day.dayNum / 100 % 100, holidayName = dev.plattnericus.pokyh.core.util.holidayNameOn(day.dayNum)),
        modifier = Modifier.at(Rect(day.x, plan.top + gap, day.x + plan.columnWidth, plan.top + plan.tall - gap), density),
        compact = true,
        letters = if (with(density) { plan.columnWidth.toDp() } >= 100.dp) 1.3f else 1f,
        plate = true,
        onClick = if (day.kind != DayKind.ALL_CANCELLED && day.kind != DayKind.HOLIDAY) day.slots.firstOrNull()?.let { s -> { onTap(s) } } else null,
    )
}

/**
 * ONE translucent grey block over the column, from exactly where the absence starts to where it
 * ends, with its label in the middle — the way WebUntis marks a Vorentschuldigung. Only the text
 * colour says which: pastel green for Vorentschuldigung and Entschuldigt, pastel red for Unentschuldigt. Not clickable, so a tap still reaches the
 * lesson underneath.
 *
 * On a narrow column (a phone's week grid) the short label ("Vorentsch.") is used so the text can
 * stay readable.
 */
@Composable
private fun Absences(plan: WeekPlan, away: List<PlannedAbsence>, density: Density) {
    val isDark = PokyhTheme.colors.isDark
    fun rect(a: PlannedAbsence) = Rect(a.day.x, plan.y(a.band.startMinute), a.day.x + plan.columnWidth, plan.y(a.band.endMinute))
    fun ink(a: PlannedAbsence) = when {
        a.band.mark == AbsenceMark.ABSENT -> if (isDark) Color(0xFFEF4444) else Color(0xFFB91C1C)
        else -> if (isDark) Color(0xFF22C55E) else Color(0xFF15803D)
    }
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            for (a in away) {
                val rect = rect(a)
                // A hairline of light along the edge: a dark outline on a dark block was invisible.
                drawPlate(rect, if (isDark) Color(0xE014171D) else Color(0xE6CBD5E1), if (isDark) Color.White.copy(alpha = 0.24f) else Color(0xFF64748B).copy(alpha = 0.55f))
                if (a.wholeDay) continue
                val label = plan.absenceLabels.getValue(a.band.mark)
                clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                    drawText(label, ink(a), Offset(rect.left + (rect.width - label.size.width) / 2, rect.top + (rect.height - label.size.height) / 2))
                }
            }
        },
    )
    for (a in away) if (a.wholeDay) {
        val label = plan.absenceLabels.getValue(a.band.mark)
        val color = ink(a)
        Box(Modifier.at(rect(a), density), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelSpriteArt(PixelSprite.Excused, width = minOf(120.dp, with(density) { plan.columnWidth.toDp() } * 0.78f))
                Spacer(Modifier.size(with(density) { label.size.width.toDp() }, with(density) { label.size.height.toDp() }).drawBehind { drawText(label, color) })
            }
        }
    }
}

/**
 * The week for who hears it or goes through it with keys: an empty box over everything that is
 * drawn, saying in full even what the cell is too narrow to show (a replaced lesson's sliver).
 */
@Composable
private fun Apart(plan: WeekPlan, away: List<PlannedAbsence>, density: Density, onTap: (MergedSlot) -> Unit) {
    for (day in plan.days) {
        val label = "${day.label.layout.layoutInput.text} ${day.number.layout.layoutInput.text}"
        Box(Modifier.at(Rect(day.x, 0f, day.x + plan.columnWidth, plan.top), density).semantics { contentDescription = label })
    }
    for (cell in plan.cells) {
        val open = { onTap(cell.cell.slot) }
        Box(
            Modifier.at(cell.rect, density)
                .semantics { contentDescription = cell.spoken; onClick { open(); true } }
                .onKeyEvent { e -> (e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter) && e.type == KeyEventType.KeyUp && run { open(); true } }
                .focusable(),
        )
    }
    for (a in away) Box(
        Modifier.at(Rect(a.day.x, plan.y(a.band.startMinute), a.day.x + plan.columnWidth, plan.y(a.band.endMinute)), density)
            .semantics { contentDescription = a.band.mark.label },
    )
}

/**
 * `SpecialDayCard`'s `config` table (TimetableView.swift), ported to a [SpecialDaySpec], with the
 * web's pixel scenes for the days without lessons: a holiday looks like the time of year of
 * [month] (1–12), the weekend stays as it is.
 */
fun specialDaySpecFor(kind: DayKind, month: Int = 0, holidayName: String? = null): SpecialDaySpec {
    val t = I18n.s.timetable
    return when (kind) {
        // The break's own name ("Herbstferien") where the school's holidays are known.
        DayKind.HOLIDAY -> SpecialDaySpec(PokyhIcons.holiday, Brand.orange, holidayName ?: t.holiday, t.noLessons, sprite = if (month in 1..12) holidaySprite(month, wholeWeek = false) else null)
        DayKind.WEEKEND -> SpecialDaySpec(PokyhIcons.weekend, Brand.success, t.weekend, t.free)
        DayKind.ALL_CANCELLED -> SpecialDaySpec(PokyhIcons.failed, Brand.danger, t.cancelled, t.allCancelled, sprite = PixelSprite.Cancelled)
        DayKind.ALL_REPLACEMENT -> SpecialDaySpec(PokyhIcons.replacement, Brand.accent, t.substitution, t.allReplaced, sprite = PixelSprite.Swap)
        DayKind.FULL_DAY_EVENT -> SpecialDaySpec(PokyhIcons.timetable, Brand.accent, t.event, t.allDay, sprite = PixelSprite.Event)
        DayKind.NORMAL -> SpecialDaySpec(PokyhIcons.timetable, Brand.accent, "", "")
    }
}
