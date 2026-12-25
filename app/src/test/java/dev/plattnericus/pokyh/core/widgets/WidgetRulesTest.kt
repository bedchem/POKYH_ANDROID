package dev.plattnericus.pokyh.core.widgets

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRulesTest {
    private val zone = ZoneId.of("Europe/Rome")
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun lesson(id: Int, day: Int, from: Int, to: Int, cancelled: Boolean = false) =
        LessonSnapshot(id, "Mathematik", "B12", "MUS", at(day, from), at(day, to), cancelled, false)

    private val timetable = TimetableSnapshot(1, "anna", listOf(lesson(3, 23, 8, 9), lesson(2, 22, 9, 10), lesson(1, 22, 8, 9), lesson(4, 22, 10, 11, cancelled = true), lesson(5, 22, 11, 12)))

    @Test
    fun `today shows what is still to come today`() {
        assertEquals(listOf(1, 2, 4, 5), WidgetRules.lessonsToday(timetable, at(22, 7), zone).map { it.id })
        assertEquals(listOf(4, 5), WidgetRules.lessonsToday(timetable, at(22, 10), zone).map { it.id })
        assertTrue(WidgetRules.lessonsToday(timetable, at(22, 12), zone).isEmpty())
    }

    @Test
    fun `a cancelled lesson is never the one that counts`() {
        assertEquals(2, WidgetRules.lessonNow(timetable, at(22, 9, 30), zone)?.id)
        assertEquals(5, WidgetRules.lessonNow(timetable, at(22, 10, 15), zone)?.id)
        assertNull(WidgetRules.lessonNow(timetable, at(22, 13), zone))
    }

    @Test
    fun `after lunch the next menu counts, days without dishes are skipped`() {
        val menu = MenuSnapshot(1, "anna", listOf(MenuDaySnapshot("2026-12-24", listOf(MenuDishSnapshot("Knödel"))), MenuDaySnapshot("2026-12-23", emptyList()), MenuDaySnapshot("2026-12-22", listOf(MenuDishSnapshot("Lasagne")))))
        assertEquals("2026-12-22", WidgetRules.meal(menu, LocalDateTime.of(2026, 12, 22, 13, 59))?.date)
        assertEquals("2026-12-24", WidgetRules.meal(menu, LocalDateTime.of(2026, 12, 22, 14, 0))?.date)
        assertNull(WidgetRules.meal(menu, LocalDateTime.of(2026, 12, 24, 15, 0)))
    }

    @Test
    fun `a menu kept by an older version is still read`() {
        val old = """{"generatedAtEpochMs":1,"owner":"anna","days":[{"date":"2026-12-22","dishes":["Lasagne","Salat"],"lead":"Lasagne","photo":null}]}"""
        val menu = Json { ignoreUnknownKeys = true }.decodeFromString(MenuSnapshot.serializer(), old)
        assertEquals(listOf("Lasagne", "Salat"), menu.days.single().dishes.map { it.name })
    }

    private val todos = listOf(TodoSnapshot("a", "Later", at(24, 8)), TodoSnapshot("b", "Undated"), TodoSnapshot("c", "Soon", at(22, 8)))

    @Test
    fun `open to-dos are sorted by due time and leave out ticked ones`() {
        assertEquals(listOf("c", "a", "b"), WidgetRules.openTodos(TodosSnapshot(1, "anna", todos)).map { it.id })
        assertEquals(listOf("a", "b"), WidgetRules.openTodos(TodosSnapshot(1, "anna", todos, setOf("c"))).map { it.id })
    }

    @Test
    fun `a tick survives a reload until the server knows it`() {
        val before = TodosSnapshot(1, "Anna", todos, setOf("c"))
        assertEquals(setOf("c"), WidgetRules.withTicks(todos, before, "anna", 2).ticked)
        assertEquals(emptySet<String>(), WidgetRules.withTicks(todos.filter { it.id != "c" }, before, "anna", 2).ticked)
        assertEquals("another account's tick is not taken over", emptySet<String>(), WidgetRules.withTicks(todos, before, "ben", 2).ticked)
    }

    @Test
    fun `the next lesson may be tomorrow, and says what follows it that day`() {
        val lessons = TimetableSnapshot(1, "anna", listOf(lesson(1, 24, 8, 9), lesson(2, 25, 9, 10), lesson(3, 25, 8, 9), lesson(4, 26, 8, 9)))
        val next = WidgetRules.nextUp(lessons, at(24, 12))
        assertEquals(3, next?.id)
        assertEquals(listOf(2), WidgetRules.after(lessons, next!!, zone).map { it.id })
    }

    @Test
    fun `the day shown is today until its last lesson is over, and never one that is all cancelled`() {
        val lessons = TimetableSnapshot(1, "anna", listOf(lesson(1, 24, 8, 9), lesson(2, 25, 8, 9, cancelled = true), lesson(3, 26, 8, 9)))
        assertEquals(24, WidgetRules.schoolDay(lessons, at(24, 8), zone)?.date?.dayOfMonth)
        assertEquals(26, WidgetRules.schoolDay(lessons, at(24, 10), zone)?.date?.dayOfMonth)
        assertEquals(null, WidgetRules.schoolDay(lessons, at(26, 10), zone))
    }

    @Test
    fun `the widgets are drawn again when a lesson starts or ends, after lunch and at midnight`() {
        val lessons = TimetableSnapshot(1, "anna", listOf(lesson(1, 24, 8, 9)))
        assertEquals(at(24, 8), WidgetRules.nextChange(lessons, at(24, 7), zone))
        assertEquals(at(24, 9), WidgetRules.nextChange(lessons, at(24, 8), zone))
        assertEquals(at(24, 14), WidgetRules.nextChange(lessons, at(24, 9), zone))
        assertEquals(at(25, 0), WidgetRules.nextChange(lessons, at(24, 15), zone))
    }
}
