package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.SlotKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekGridLayoutTest {
    private fun cell(key: String, from: Int, to: Int, cancelled: Boolean = false): GridCell {
        val entry = TimetableEntry(
            id = key.hashCode(), lessonId = 1, date = 20261215, startTime = from / 60 * 100 + from % 60,
            endTime = to / 60 * 100 + to % 60, subjectName = key, subjectLong = key, teacherName = "",
            roomName = "", isExam = false, isCancelled = cancelled, isSubstitution = false, isAdditional = false,
        )
        val kind = if (cancelled) SlotKind.CANCELLED else SlotKind.NORMAL
        return GridCell(key, MergedSlot(display = entry, kind = kind), entry, kind, from, to)
    }

    private fun layout(vararg cells: GridCell) = resolveHorizontal(replaced(cells.toList()))

    private fun List<GridCell>.at(subject: String, from: Int) = first { it.entry.subjectName == subject && it.startMinute == from }

    /** 15 December: a long substitution, a group's lesson starting in its last period. */
    @Test fun aStandInStartingInsideALessonReplacesItOverTheWholeStretch() {
        val out = layout(cell("IT-Gr2", 845, 1005), cell("M-Gr2", 955, 1005))
        assertEquals(2, out.size)
        val gone = out.first { it.entry.subjectName == "IT-Gr2" }
        val math = out.first { it.entry.subjectName == "M-Gr2" }
        // One replacement: both over the replaced lesson's whole stretch, side by side.
        assertEquals(SlotKind.CANCELLED, gone.kind)
        assertEquals(845 to 1005, gone.startMinute to gone.endMinute)
        assertEquals(750 to 250, gone.start to gone.width)
        assertEquals(SlotKind.NORMAL, math.kind)
        assertEquals(845 to 1005, math.startMinute to math.endMinute)
        assertEquals(0 to 750, math.start to math.width)
        // ...and the stand-in still knows its own times.
        assertEquals(955 to 1005, math.actualStart to math.actualEnd)
    }

    @Test fun twoLessonsInsideOneKeepTheirOwnTimes() {
        val out = layout(cell("long", 845, 1005), cell("a", 895, 945), cell("b", 955, 1005))
        assertEquals(SlotKind.CANCELLED, out.first { it.entry.subjectName == "long" }.kind)
        assertEquals(895 to 945, out.first { it.entry.subjectName == "a" }.let { it.startMinute to it.endMinute })
        assertEquals(955 to 1005, out.first { it.entry.subjectName == "b" }.let { it.startMinute to it.endMinute })
        assertTrue(out.all { it.actualStart == null })
    }

    @Test fun lessonsStartingTogetherShareTheColumn() {
        val out = layout(cell("A", 795, 845), cell("B", 800, 845))
        assertEquals(2, out.size)
        assertEquals(listOf(0 to 500, 500 to 500), out.map { it.start to it.width })
        assertTrue(out.none { it.kind == SlotKind.CANCELLED })
    }

    @Test fun aCancellationBesideTheLessonKeepsItsQuarter() {
        val out = layout(cell("gone", 470, 520, cancelled = true), cell("on", 470, 520))
        assertEquals(0 to 750, out.at("on", 470).let { it.start to it.width })
        assertEquals(750 to 250, out.at("gone", 470).let { it.start to it.width })
    }

    @Test fun aLessonAloneTakesTheWholeColumn() {
        val out = layout(cell("A", 470, 520), cell("B", 520, 570))
        assertTrue(out.all { it.start == 0 && it.width == 1000 && it.kind == SlotKind.NORMAL })
    }
}
