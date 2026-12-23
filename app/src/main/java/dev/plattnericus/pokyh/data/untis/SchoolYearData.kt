package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Which of the school's years hold nothing of the pupil. WebUntis lists the school's years
 * (getSchoolyears), also those from before the pupil came: picking one of them only led to empty
 * pages, so the pickers leave them out. Same rules as the backend (webuntis/schoolYearData.ts) and
 * iOS (SchoolYearData).
 *
 * Asked as sparingly as it goes: the absences of all past years in one request, which already
 * settles most of them; for the others the year's lessons; and only where there are none either, a
 * month of the timetable near the start and near the end of the year. A year is left out only when
 * all of that came back empty (or closed to the account). Without a clear answer it stays.
 */
object SchoolYearData {
    enum class Finding { SOME, NONE, UNKNOWN }

    /** A usable row of getSchoolyears; the days are YYYYMMDD numbers. */
    data class Row(val id: Int?, val startDate: Int, val endDate: Int) {
        /** The calendar year it begins in, the year the pickers name. */
        val year: Int get() = startDate / 10000
    }

    /** [empty]: the years without anything of the pupil; [sure]: every year got a clear answer. */
    data class Result(val empty: Set<Int>, val sure: Boolean)

    /** How the years are looked at. A read that throws counts as unknown. */
    interface Reads {
        /** The first day of every absence in the range; empty also where they are closed to the account. */
        suspend fun absenceDays(from: Int, to: Int): List<Int>

        /** The pupil's lessons of the school year with this WebUntis id. */
        suspend fun lessons(yearId: Int): Finding

        /** The pupil's own timetable in the range, always within one school year. */
        suspend fun timetable(from: LocalDate, to: LocalDate): Finding
    }

    /** Requests to WebUntis at a time. */
    private const val AT_ONCE = 4

    fun rows(schoolyears: JsonDyn): List<Row> = schoolyears.array.mapNotNull { y ->
        val start = y["startDate"].int ?: return@mapNotNull null
        val end = y["endDate"].int ?: return@mapNotNull null
        if (dateOf(start) == null || dateOf(end) == null || end < start) null else Row(y["id"].int, start, end)
    }

    /** Whether a grading list names lessons: every lesson the pupil had that year, graded or not. */
    fun lessonsIn(json: JsonDyn): Finding {
        val data = json["data"].dictionary
        val lessons = data["lessons"] ?: data["lesson"] ?: return Finding.UNKNOWN
        return if (lessons.array.isEmpty()) Finding.NONE else Finding.SOME
    }

    /** Whether a timetable answer has any entry. */
    fun entriesIn(json: JsonDyn): Finding = when {
        "days" !in json.dictionary -> Finding.UNKNOWN
        json["days"].array.any { it["gridEntries"].array.isNotEmpty() } -> Finding.SOME
        else -> Finding.NONE
    }

    /**
     * Where a year's timetable is looked at: a month from its third week on and one up to two weeks
     * before its end, so neither the holidays nor joining or leaving during the year hides it. A
     * short year as a whole.
     */
    fun timetableWindows(startDate: Int, endDate: Int): List<Pair<LocalDate, LocalDate>> {
        val start = dateOf(startDate) ?: return emptyList()
        val end = dateOf(endDate) ?: return emptyList()
        if (start.plusDays(90) > end) return listOf(start to end)
        return listOf(start.plusDays(14) to start.plusDays(44), end.minusDays(44) to end.minusDays(14))
    }

    /** The years among [rows] without anything of the pupil; the caller leaves out the running one. */
    suspend fun yearsWithoutData(rows: List<Row>, reads: Reads): Result {
        if (rows.isEmpty()) return Result(emptySet(), sure = true)
        val days = quietly(null) { reads.absenceDays(rows.minOf { it.startDate }, rows.maxOf { it.endDate }) }
        val gate = Semaphore(AT_ONCE)
        val found = coroutineScope {
            rows.map { row -> async { gate.withPermit { look(row, days, reads) } } }.awaitAll()
        }
        // Two rows can begin in the same year: it is empty only when both are.
        val kept = rows.filterIndexed { i, _ -> found[i] != Finding.NONE }.map { it.year }.toSet()
        return Result(rows.map { it.year }.toSet() - kept, sure = Finding.UNKNOWN !in found)
    }

    private suspend fun look(row: Row, days: List<Int>?, reads: Reads): Finding {
        if (days?.any { it in row.startDate..row.endDate } == true) return Finding.SOME
        val lessons = if (row.id == null) Finding.UNKNOWN else quietly(Finding.UNKNOWN) { reads.lessons(row.id) }
        if (lessons == Finding.SOME) return Finding.SOME
        var clear = days != null && lessons == Finding.NONE
        for ((from, to) in timetableWindows(row.startDate, row.endDate)) {
            when (quietly(Finding.UNKNOWN) { reads.timetable(from, to) }) {
                Finding.SOME -> return Finding.SOME
                Finding.UNKNOWN -> clear = false
                Finding.NONE -> Unit
            }
        }
        return if (clear) Finding.NONE else Finding.UNKNOWN
    }

    private suspend fun <T> quietly(otherwise: T, read: suspend () -> T): T = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        otherwise
    }

    private fun dateOf(n: Int): LocalDate? =
        if (n !in 1900_01_01..2999_12_31) null else runCatching { LocalDate.of(n / 10000, n / 100 % 100, n % 100) }.getOrNull()
}
