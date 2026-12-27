package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.core.i18n.StringsEn
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.SlotKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a screen reader says of a lesson in the week. */
class SpokenLessonTest {
    // 2026-12-14 is a Monday.
    private fun entry(exam: Boolean = false, cancelled: Boolean = false, substitution: Boolean = false, long: String = "Mathematics") = TimetableEntry(
        id = 1, lessonId = 1, date = 20261214, startTime = 750, endTime = 840, subjectName = "M", subjectLong = long, teacherName = "RoM", roomName = "204",
        isExam = exam, isCancelled = cancelled, isSubstitution = substitution, isAdditional = false,
    )

    private fun spoken(entry: TimetableEntry, kind: SlotKind = SlotKind.NORMAL, from: Int? = null, to: Int? = null) = spokenLesson(
        GridCell("k", MergedSlot(display = entry, kind = kind), entry, kind, 470, 520, actualStart = from, actualEnd = to),
        StringsEn.timetable, StringsEn.common.weekdays,
    )

    @Test
    fun `the day and the time come first`() = assertEquals("Monday, 07:50–08:40, Mathematics, RoM, 204", spoken(entry()))

    @Test
    fun `what the colour says is said`() {
        assertEquals("Monday, 07:50–08:40, Mathematics, RoM, 204, Exam", spoken(entry(exam = true)))
        assertEquals("Monday, 07:50–08:40, Mathematics, RoM, 204, Cancelled", spoken(entry(exam = true, cancelled = true)))
        assertEquals("Monday, 07:50–08:40, Mathematics, RoM, 204, Substitute", spoken(entry(substitution = true)))
        assertEquals("Monday, 07:50–08:40, Mathematics, RoM, 204, Event", spoken(entry(), SlotKind.EVENT))
    }

    @Test
    fun `a stand-in's own times, and the short name where there is no long one`() =
        assertEquals("Monday, 09:30–10:20, M, RoM, 204, Substitute", spoken(entry(long = ""), SlotKind.REPLACEMENT, 570, 620))
}
