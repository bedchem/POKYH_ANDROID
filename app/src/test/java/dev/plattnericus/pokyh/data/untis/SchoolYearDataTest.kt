package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.untis.SchoolYearData.Finding
import dev.plattnericus.pokyh.data.untis.SchoolYearData.Result
import dev.plattnericus.pokyh.data.untis.SchoolYearData.Row
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The backend's rules (tests/schoolYearData.test.mjs): a year is left out only when it is clearly empty. */
class SchoolYearDataTest {
    private fun year(y: Int, id: Int? = y - 2000) = Row(id, y * 10000 + 905, (y + 1) * 10000 + 612)

    private open class Pupil(val absences: List<Int> = emptyList(), val lessons: List<Int> = emptyList(), val timetable: List<Int> = emptyList()) : SchoolYearData.Reads {
        val askedAbsences = CopyOnWriteArrayList<Pair<Int, Int>>()
        val askedLessons = CopyOnWriteArrayList<Int>()

        override suspend fun absenceDays(from: Int, to: Int): List<Int> {
            askedAbsences += from to to
            return absences.map { it * 10000 + 1103 }
        }

        override suspend fun lessons(yearId: Int): Finding {
            askedLessons += yearId + 2000
            return if (yearId + 2000 in lessons) Finding.SOME else Finding.NONE
        }

        override suspend fun timetable(from: LocalDate, to: LocalDate): Finding =
            if ((if (from.monthValue >= 8) from.year else from.year - 1) in timetable) Finding.SOME else Finding.NONE
    }

    private fun look(rows: List<Row>, pupil: SchoolYearData.Reads) = runBlocking { SchoolYearData.yearsWithoutData(rows, pupil) }

    @Test
    fun `the years before the pupil came are empty, the rest is not`() {
        val pupil = Pupil(absences = listOf(2024, 2025))
        assertEquals(Result(setOf(2023), sure = true), look(listOf(year(2023), year(2024), year(2025)), pupil))
        assertEquals("all years in one request", listOf(20230905 to 20260612), pupil.askedAbsences.toList())
        assertEquals("a year with an absence is settled", listOf(2023), pupil.askedLessons.toList())
    }

    @Test
    fun `a year without an absence is kept for its lessons or its timetable`() {
        assertEquals(Result(setOf(2023), sure = true), look(listOf(year(2023), year(2024), year(2025)), Pupil(lessons = listOf(2024), timetable = listOf(2025))))
    }

    @Test
    fun `without a clear answer a year stays`() {
        val rows = listOf(year(2024), year(2025))
        val unclear = listOf(
            object : Pupil() { override suspend fun absenceDays(from: Int, to: Int): List<Int> = throw IOException("down") },
            object : Pupil() { override suspend fun lessons(yearId: Int) = Finding.UNKNOWN },
            object : Pupil() { override suspend fun lessons(yearId: Int): Finding = throw IOException("down") },
            object : Pupil() { override suspend fun timetable(from: LocalDate, to: LocalDate) = Finding.UNKNOWN },
        )
        for (pupil in unclear) assertEquals(Result(emptySet(), sure = false), look(rows, pupil))
        assertEquals(Result(emptySet(), sure = false), look(listOf(year(2024, id = null)), Pupil()))
    }

    @Test
    fun `two rows beginning in the same year are empty only together`() {
        val rows = listOf(year(2024), Row(900, 20240701, 20240731))
        assertEquals(emptySet<Int>(), look(rows, Pupil(lessons = listOf(2024))).empty)
        assertEquals(setOf(2024), look(rows, Pupil()).empty)
        assertEquals(Result(emptySet(), sure = true), look(emptyList(), Pupil()))
    }

    @Test
    fun `the timetable is looked at near both ends, inside the year`() {
        val windows = SchoolYearData.timetableWindows(20240905, 20250613).map { (from, to) -> "$from $to" }
        assertEquals(listOf("2024-09-19 2024-10-19", "2025-04-30 2025-05-30"), windows)
        assertEquals(1, SchoolYearData.timetableWindows(20240701, 20240731).size)
    }

    @Test
    fun `reading the answers`() {
        assertEquals(Finding.SOME, SchoolYearData.lessonsIn(JsonDyn.parse("""{"data":{"lessons":[{"id":1}]}}""")))
        assertEquals(Finding.NONE, SchoolYearData.lessonsIn(JsonDyn.parse("""{"data":{"lessons":[]}}""")))
        assertEquals(Finding.UNKNOWN, SchoolYearData.lessonsIn(JsonDyn.parse("""{"data":[]}""")))
        assertEquals(Finding.SOME, SchoolYearData.entriesIn(JsonDyn.parse("""{"days":[{"gridEntries":[]},{"gridEntries":[{}]}]}""")))
        assertEquals(Finding.NONE, SchoolYearData.entriesIn(JsonDyn.parse("""{"days":[]}""")))
        assertEquals(Finding.UNKNOWN, SchoolYearData.entriesIn(JsonDyn.parse("""{"errorCode":"MULTIPLE_SCHOOLYEARS_IN_RANGE"}""")))
        val rows = SchoolYearData.rows(JsonDyn.parse("""[{"id":7,"startDate":20210906,"endDate":20220616},{"id":8,"startDate":20221301,"endDate":20230616},{"name":"x"}]"""))
        assertEquals(listOf(Row(7, 20210906, 20220616)), rows)
        assertTrue(rows.single().year == 2021)
    }
}
