package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.core.i18n.TimetableStrings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.SlotKind
import dev.plattnericus.pokyh.data.untis.splitChanged

// How a day's lessons share their column: numbers only, nothing of the screen.

/**
 * One thing to draw in a day column, already resolved to the time range *and* the slice of the
 * column's width it occupies.
 *
 * Slots are not that. A [SlotKind.REPLACEMENT] slot is *two* lessons — the cancelled one it is
 * filed under and the one that happens — and it carries the cancelled entry as its `display`, so
 * its times are the cancelled lesson's. Laying out from slots directly is what produced a
 * replacement drawn from 07:50 when it starts at 09:30. Flattening to cells first means every
 * box on screen has one entry, one time range, and one thing it opens when tapped.
 *
 * [start]/[width] are per-mille of the column, straight from WebUntis where it supplies them.
 */
internal data class GridCell(
    val key: String,
    /** What a tap opens — not always the same object the cell draws. */
    val slot: MergedSlot,
    val entry: TimetableEntry,
    val kind: SlotKind,
    val startMinute: Int,
    val endMinute: Int,
    /** Left edge, per-mille of the column width. */
    val start: Int = 0,
    /** Width, per-mille of the column width. */
    val width: Int = PerMille,
    /** The lesson's own times, when it is drawn over the whole lesson it replaces. */
    val actualStart: Int? = null,
    val actualEnd: Int? = null,
) {
    val isCancelled: Boolean get() = kind == SlotKind.CANCELLED || entry.isCancelled

    fun overlaps(other: GridCell): Boolean =
        startMinute < other.endMinute && other.startMinute < endMinute
}

internal const val PerMille = 1000

/**
 * Flattens a day's slots into the boxes the column draws.
 *
 * Every cell is a full cell — a cancelled lesson included. It used to collapse to a 9dp strip
 * whenever anything ran alongside it, and that is what this replaces: the strips were lane-
 * numbered by their position in the list rather than by what they actually overlapped, so two
 * cancellations that never shared a minute were still stacked on different sides of the column
 * (one flush right, one inset) while the lesson beside them gave up width for *both*. A column
 * with two cancellations ended up with a lesson squeezed to half width, two red slivers at
 * different depths, and a band of dead space above them where nothing was drawn at all.
 *
 * **The result is deduplicated**, and it has to be. One lesson that covers two cancelled periods
 * is filed under both of them, so `buildSlots` hands back two [SlotKind.REPLACEMENT] slots with
 * the *same* replacement — two identical cells. They used to land exactly on top of each other
 * and go unnoticed; [resolveHorizontal] gives each one its own lane, which is how a Monday with
 * one event and two cancellations turned into three slivers too narrow to draw anything in.
 */
internal fun buildGridCells(slots: List<MergedSlot>): List<GridCell> {
    val cells = mutableListOf<GridCell>()

    for (slot in slots) {
        val replacement = slot.replacement
        if (slot.kind == SlotKind.REPLACEMENT && replacement != null) {
            // The lesson that happens, at its own times.
            cells += GridCell(
                key = slot.id + "-active",
                slot = MergedSlot(
                    id = slot.id + "-active",
                    display = replacement,
                    replacement = slot.display,
                    kind = SlotKind.REPLACEMENT,
                ),
                entry = replacement,
                kind = SlotKind.REPLACEMENT,
                startMinute = Fmt.minutes(replacement.startTime),
                endMinute = Fmt.minutes(replacement.endTime),
            )
            // The cancelled original gets a cell of its own ONLY when it isn't already in the
            // list as a standalone cancellation. It is whenever the replacement covers just part
            // of it (those land in different time groups, so `buildSlots` emits both); when the
            // two share an hour there is no standalone slot and this is the only chance to
            // show it.
            val standaloneExists = slots.any { it.kind == SlotKind.CANCELLED && it.display.id == slot.display.id }
            if (!standaloneExists) {
                cells += GridCell(
                    key = slot.id + "-cancelled",
                    slot = MergedSlot(
                        id = slot.id + "-cancelled",
                        display = slot.display,
                        replacement = replacement,
                        kind = SlotKind.CANCELLED,
                    ),
                    entry = slot.display,
                    kind = SlotKind.CANCELLED,
                    startMinute = Fmt.minutes(slot.display.startTime),
                    endMinute = Fmt.minutes(slot.display.endTime),
                )
            }
        } else {
            cells += GridCell(
                key = slot.id,
                slot = slot,
                entry = slot.display,
                kind = slot.kind,
                startMinute = Fmt.minutes(slot.display.startTime),
                endMinute = Fmt.minutes(slot.display.endTime),
            )
        }
    }

    return resolveHorizontal(
        replaced(
            cells
                // A zero-length period has no height to draw and overlaps nothing, so it would share
                // a lane with the lesson at the same minute and paint on top of it.
                .filter { it.endMinute > it.startMinute }
                .distinctBy { "${it.entry.id}-${it.startMinute}-${it.endMinute}-${it.kind}" },
        ),
    )
}

/**
 * A lesson that starts inside one already running replaces it, drawn the way WebUntis' stand-ins
 * are: the earlier one goes into the narrow lane, struck through, for its whole length, and the
 * stand-in leads beside it over the same stretch, so the two read as one replacement; its own
 * times are written in it. Where several lessons start inside the same one, each keeps its own
 * times. Lessons starting together (within [StaggerMinutes]) stay side by side. iOS does the same.
 */
internal fun replaced(cells: List<GridCell>): List<GridCell> {
    val active = cells.filterNot { it.isCancelled }
    val stretch = mutableMapOf<String, Pair<Int, Int>>()
    val marked = cells.map { cell ->
        val later = active.filter {
            it.key != cell.key && it.startMinute - cell.startMinute >= StaggerMinutes && it.startMinute < cell.endMinute
        }
        if (cell.isCancelled || later.isEmpty()) return@map cell
        if (later.size == 1) {
            val b = later.first()
            val before = stretch[b.key]
            stretch[b.key] = if (before != null) {
                minOf(before.first, cell.startMinute) to maxOf(before.second, cell.endMinute)
            } else {
                cell.startMinute to maxOf(cell.endMinute, b.endMinute)
            }
        }
        cell.copy(kind = SlotKind.CANCELLED)
    }
    return marked.map { cell ->
        val span = stretch[cell.key] ?: return@map cell
        if (span.first == cell.startMinute && span.second == cell.endMinute) return@map cell
        cell.copy(startMinute = span.first, endMinute = span.second, actualStart = cell.startMinute, actualEnd = cell.endMinute)
    }
}

/**
 * Decides how wide each cell is and which side of the column it sits on.
 *
 * Two rules, and between them they settle every arrangement in the grid:
 *
 *  - **The lesson that happens leads.** Cancelled cells are laid out last, so they take the
 *    trailing lane and the lesson you actually have to attend keeps the leading edge. Before
 *    this the sides came from WebUntis's own `layoutStartPosition`, which puts the cancellation
 *    first whenever it starts earlier — a column where the thing to read was pushed right and
 *    the thing that isn't happening got the margin.
 *  - **A shared column splits [ActiveShare]/the rest, not down the middle.** A cancellation only
 *    has to be seen; the lesson beside it has to be *read*, and at a sixth of the screen an even
 *    split leaves neither legible.
 *
 * A cell widens into any lane that is free for its whole duration, so the common case — one
 * cancelled block with nothing overlapping it — is still a full-width cell, not a quarter of one.
 */
internal fun resolveHorizontal(cells: List<GridCell>): List<GridCell> {
    // Happening first, so cancellations fill in around them rather than the other way round.
    val ordered = cells.sortedWith(
        compareBy({ it.isCancelled }, { it.startMinute }, { -(it.endMinute - it.startMinute) }),
    )
    return sideBySide(ordered)
}

/** The first lane free for each cell's whole duration, in the given order. */
private fun lanes(ordered: List<GridCell>): Map<String, Int> {
    val lanes = mutableMapOf<String, Int>()
    for (cell in ordered) {
        var lane = 0
        while (ordered.any { it.key != cell.key && lanes[it.key] == lane && it.overlaps(cell) }) lane++
        lanes[cell.key] = lane
    }
    return lanes
}

/** Cells that share the column side by side, each widened into any lane that stays free for it. */
private fun sideBySide(ordered: List<GridCell>): List<GridCell> {
    val lanes = lanes(ordered)
    val laneCount = (lanes.values.maxOrNull() ?: 0) + 1

    // Two lanes with the trailing one holding nothing but cancellations is the arrangement worth
    // weighting. Anything more crowded splits evenly — there is no "the important one" to favour.
    // ...and only when there is actually a lesson in the leading lane to favour. Two
    // cancellations overlapping each other and nothing else is two of the same thing, and
    // giving one of them three quarters of the column would be arbitrary.
    val trailing = ordered.filter { lanes[it.key] == 1 }
    val leading = ordered.filter { lanes[it.key] == 0 }
    val weighted = laneCount == 2 &&
        trailing.isNotEmpty() &&
        trailing.all { it.isCancelled } &&
        leading.any { !it.isCancelled }
    val edges = if (weighted) {
        listOf(0, ActiveShare, PerMille)
    } else {
        (0..laneCount).map { it * PerMille / laneCount }
    }

    return ordered.map { cell ->
        val lane = lanes.getValue(cell.key)
        var last = lane
        while (last + 1 < laneCount &&
            ordered.none { it.key != cell.key && lanes[it.key] == last + 1 && it.overlaps(cell) }
        ) {
            last++
        }
        cell.copy(start = edges[lane], width = edges[last + 1] - edges[lane])
    }
}

/**
 * How much later than a lesson already running another one has to start to replace it there;
 * closer together they count as starting together.
 */
private const val StaggerMinutes = 15

/** What the lesson that happens keeps when a cancellation runs alongside it. */
private const val ActiveShare = 750

/** How a single part of a field is drawn — see [WeekPlan]. */
internal enum class PartMark { Plain, Added, Removed }

/**
 * A comma-joined field split into the parts a cell draws, **changed ones first**.
 *
 * Two kinds of change, and both get a badge, because both are things you have to act on:
 *
 *  - **Added** — the room the lesson moved into, the teacher standing in. Blue.
 *  - **Removed** — a teacher who is out and not replaced, which WebUntis reports by dropping the
 *    name from the current list and leaving it in `original*`. Without this the cell simply had
 *    one fewer name on it and nothing said why.
 *
 * A lesson moved into an extra room arrives as `"Inf VI, a+2/05"` with only `Inf VI` flagged, and
 * the cell that has to show it is often a fraction of a column wide. Leading with the parts that
 * changed means the thing worth reading is the thing that survives the truncation; in a [dense]
 * cell the unchanged parts are dropped outright rather than eaten by an ellipsis.
 */
internal fun fieldParts(
    joined: String,
    added: List<String>,
    original: String?,
    dense: Boolean,
): List<Pair<String, PartMark>> {
    val current = splitChanged(joined, added)
        .map { (text, isAdded) -> text to if (isAdded) PartMark.Added else PartMark.Plain }
    val present = current.map { it.first }
    val gone = splitChanged(original.orEmpty(), emptyList())
        .map { it.first }
        .filter { it !in present }
        .map { it to PartMark.Removed }

    // Where somebody stands in, their name says it all; who is away is in the lesson's sheet. Both
    // side by side never fit a column, and left a red chip with nothing but "…" in it.
    val shownGone = if (current.any { it.second == PartMark.Added }) emptyList() else gone
    val parts = (current + shownGone).sortedBy { it.second == PartMark.Plain }
    if (dense && parts.any { it.second != PartMark.Plain }) {
        return parts.filter { it.second != PartMark.Plain }
    }
    return parts
}

/**
 * A lesson for whoever hears the page: the day and the time first, which the grid only shows, and at the
 * end what its colour says.
 */
internal fun spokenLesson(cell: GridCell, t: TimetableStrings, weekdays: List<String>): String {
    val entry = cell.entry
    val day = runCatching { java.time.LocalDate.of(entry.date / 10000, entry.date / 100 % 100, entry.date % 100).dayOfWeek }.getOrNull()
    return listOfNotNull(
        day?.let { weekdays.getOrNull(it.ordinal) },
        "${hhmm(cell.actualStart ?: cell.startMinute)}–${hhmm(cell.actualEnd ?: cell.endMinute)}",
        entry.subjectLong.ifEmpty { entry.subjectName }.ifEmpty { entry.note ?: "" },
        entry.teacherName, entry.roomName,
        when {
            cell.isCancelled -> t.cancelled
            entry.isExam || cell.kind == SlotKind.EXAM -> t.exam
            cell.kind == SlotKind.EVENT -> t.event
            cell.kind == SlotKind.REPLACEMENT || entry.isSubstitution -> t.substitution
            else -> null
        },
    ).filter { it.isNotEmpty() }.joinToString(", ")
}

internal fun hhmm(totalMinutes: Int): String {
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return "${h / 10}${h % 10}:${m / 10}${m % 10}"
}

/**
 * A stand-in drawn over the lesson it replaces says when it really is: only the end that differs
 * from the box ("ab 15:55"), both where both do. Null for any other cell.
 */
internal fun ownTime(cell: GridCell, t: dev.plattnericus.pokyh.core.i18n.TimetableStrings): String? {
    val start = cell.actualStart ?: return null
    val end = cell.actualEnd ?: return null
    return when {
        start != cell.startMinute && end == cell.endMinute -> t.fromTime(hhmm(start))
        start == cell.startMinute && end != cell.endMinute -> t.untilTime(hhmm(end))
        else -> "${hhmm(start)}–${hhmm(end)}"
    }
}

