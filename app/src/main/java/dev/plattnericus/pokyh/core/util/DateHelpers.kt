package dev.plattnericus.pokyh.core.util

import kotlin.time.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

/**
 * Datums-/Kalenderhilfen — 1:1 portiert aus `DateHelpers.swift`, auf Basis von
 * kotlinx.datetime statt `java.time`/`Calendar`. ISO-8601-Woche, firstWeekday = Montag.
 * Modell-Felder (TimetableEntry.date, AbsenceEntry.startDate, …) bleiben rohe
 * `Int` yyyyMMdd — diese Helfer konvertieren nur an den Rändern, wo tatsächlich
 * Datumsarithmetik nötig ist.
 */

/** yyyyMMdd-Int (z. B. `TimetableEntry.date`) -> LocalDate. */
fun Int.toLocalDate(): LocalDate {
    val s = toString().padStart(8, '0')
    return LocalDate(
        year = s.substring(0, 4).toInt(),
        month = s.substring(4, 6).toInt(),
        day = s.substring(6, 8).toInt(),
    )
}

/** LocalDate -> yyyyMMdd-Int. */
fun LocalDate.toYyyyMMdd(): Int = year * 10000 + month.number * 100 + day

/** ISO-Wochentag: Montag = 1 … Sonntag = 7 (kotlinx.datetime.DayOfWeek ist wie java.time geordnet). */
private val LocalDate.isoDayNumber: Int
    get() = dayOfWeek.ordinal + 1

/** Montag der Woche, die `date` enthält (ISO-8601, firstWeekday = 2 = Montag). */
fun mondayOfWeek(date: LocalDate): LocalDate = date.minus(date.isoDayNumber - 1, DateTimeUnit.DAY)

/**
 * Monday of the week that counts as "this week" (web lib/school-week.ts): once the school week is
 * over it has nothing left to come, so from Saturday 17:00 on the next week takes its place.
 */
fun schoolWeekMonday(now: java.time.LocalDateTime = java.time.LocalDateTime.now()): LocalDate {
    val monday = mondayOfWeek(LocalDate(now.year, now.monthValue, now.dayOfMonth))
    val over = now.dayOfWeek == java.time.DayOfWeek.SUNDAY || (now.dayOfWeek == java.time.DayOfWeek.SATURDAY && now.hour >= 17)
    return if (over) monday.plus(7, DateTimeUnit.DAY) else monday
}

/** The day it is, and the Monday of what counts as "this week" ([schoolWeekMonday]). */
data class SchoolDay(val date: LocalDate, val week: LocalDate) {
    companion object {
        fun now(now: java.time.LocalDateTime = java.time.LocalDateTime.now()): SchoolDay =
            SchoolDay(LocalDate(now.year, now.monthValue, now.dayOfMonth), schoolWeekMonday(now))
    }
}

/** Whether "this week" is already the coming calendar week (Saturday evening, Sunday). */
fun weekRolledOver(): Boolean = schoolWeekMonday() != mondayOfWeek(todayLocalDate())

/** Montag…Sonntag der Woche, die `date` enthält. */
fun weekRange(date: LocalDate): ClosedRange<LocalDate> {
    val monday = mondayOfWeek(date)
    return monday..monday.plus(6, DateTimeUnit.DAY)
}

/** ISO-8601-Kalenderwoche (1…53) von `date`. */
fun isoWeekNumber(date: LocalDate): Int {
    val thursday = date.plus(4 - date.isoDayNumber, DateTimeUnit.DAY)
    return (thursday.dayOfYear - 1) / 7 + 1
}

/** Heutiges Datum in der System-Zeitzone. */
fun todayLocalDate(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

/** Schuljahr-Kalender — entspricht `enum SchoolDates` aus DateHelpers.swift. */
object SchoolDates {
    fun todayNum(): Int = todayLocalDate().toYyyyMMdd()

    /** Minuten seit Mitternacht auf der Schul-Uhr (Europe/Rome) — dieselbe Zone wie die Stundenzeiten. */
    fun minuteNow(): Int = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Rome"))
        .let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }

    /** ISO-String (yyyy-MM-dd) des Montags der Woche, die `date` enthält. */
    fun mondayIso(date: LocalDate = todayLocalDate()): String = mondayOfWeek(date).toString()

    /** September of the school year a YYYYMMDD day belongs to. */
    fun schoolYearOf(dateNum: Int): Int {
        val year = dateNum / 10000
        return if (dateNum / 100 % 100 >= 9) year else year - 1
    }

    val currentSchoolYear: Int
        get() {
            val today = todayLocalDate()
            return if (today.month.number >= 9) today.year else today.year - 1
        }

    /** Schuljahresbeginn (1. September) als yyyyMMdd-Int. */
    fun yearStart(year: Int? = null): Int {
        val y = year ?: currentSchoolYear
        return y * 10000 + 901
    }

    /** Schuljahresende (30. Juni) als yyyyMMdd-Int. */
    fun yearEnd(year: Int? = null): Int {
        val y = year ?: currentSchoolYear
        return (y + 1) * 10000 + 630
    }

    /** The running school year and the three before it; what a picker offers of them: data/untis/SchoolYears.kt. */
    val availableYears: List<Int>
        get() = (0 until 4).map { currentSchoolYear - it }
}
