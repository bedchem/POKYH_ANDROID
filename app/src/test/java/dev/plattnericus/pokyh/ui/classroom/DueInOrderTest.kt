package dev.plattnericus.pokyh.ui.classroom

import dev.plattnericus.pokyh.data.model.HomeworkItem
import dev.plattnericus.pokyh.data.model.TimetableEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DueInOrderTest {
    private fun exam(day: Int, from: Int, name: String) = TimetableEntry(
        id = 1, lessonId = 1, date = day, startTime = from, endTime = from + 50, subjectName = name, subjectLong = name,
        teacherName = "", roomName = "", isExam = true, isCancelled = false, isSubstitution = false, isAdditional = false,
    )
    private fun homework(day: Int, name: String) = HomeworkItem(id = 1, subject = name, dueDate = day, text = "", completed = false)
    private fun names(due: List<Due>) = due.map { if (it is Due.Exam) it.exam.subjectName else (it as Due.Homework).homework.subject }

    @Test
    fun `exams and homework share one line of time`() {
        val due = dueInOrder(listOf(exam(20261223, 930, "C"), exam(20261221, 750, "A")), listOf(homework(20261222, "B")))
        assertEquals(listOf("A", "B", "C"), names(due))
    }

    @Test
    fun `on one day homework comes before the exams, those by their hour`() {
        val due = dueInOrder(listOf(exam(20261221, 1405, "late"), exam(20261221, 750, "early")), listOf(homework(20261221, "homework")))
        assertEquals(listOf("homework", "early", "late"), names(due))
    }

    @Test
    fun `a week with nothing in it stays empty`() = assertTrue(dueInOrder(emptyList(), emptyList()).isEmpty())
}
