package dev.plattnericus.pokyh.ui.home

import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.ui.home.HomeViewModel.MensaWeekDay
import dev.plattnericus.pokyh.ui.home.HomeViewModel.UiState
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app opens once Home is whole: with everything on it, and never held by what it does not show. */
class HomeWholeTest {
    private fun session(studentId: Int = 7) = UserSession(
        sessionId = "", bearerToken = "", studentId = studentId, klasseId = 1, klasseName = "4a", username = "anna", isParent = false,
    )

    private fun dish(id: String) = Dish(id = id, name = id, date = "2026-12-30", allergens = emptyList(), tags = emptyList())

    private fun day(date: Int, past: Boolean = false, dishes: Int = 1) = MensaWeekDay(
        date = LocalDate(2026, 12, date), weekday = "", dateLabel = "", isToday = false, isPast = past, dishes = List(dishes) { dish("$date-$it") },
    )

    private val all = UiState(
        session = session(), loadingGrades = false, examsLoaded = true, loadingMessages = false, todosLoaded = true, remindersLoaded = true,
        reportKnown = true, absencesKnown = true, loadingMensa = false, photosRead = true, loadingDishRatings = false, mensaWeek = listOf(day(30)),
    )

    @Test fun `whole once everything is there`() = assertTrue(all.whole)

    @Test fun `each block holds it by itself`() {
        val missing = mapOf(
            "grades" to all.copy(loadingGrades = true), "exam" to all.copy(examsLoaded = false), "messages" to all.copy(loadingMessages = true),
            "todos" to all.copy(todosLoaded = false), "reminders" to all.copy(remindersLoaded = false), "report" to all.copy(reportKnown = false),
            "absences" to all.copy(absencesKnown = false), "menu" to all.copy(loadingMensa = true), "photos" to all.copy(photosRead = false),
            "stars" to all.copy(loadingDishRatings = true),
        )
        missing.forEach { (what, state) -> assertFalse(what, state.whole) }
    }

    @Test fun `nothing is there at first`() = assertFalse(UiState(session = session()).whole)

    @Test fun `without a menu neither photos nor stars are waited for`() {
        val none = all.copy(photosRead = false, loadingDishRatings = true)
        assertTrue(none.copy(mensaWeek = emptyList()).whole)
        assertTrue(none.copy(mensaWeek = listOf(day(28, past = true), day(31, dishes = 0))).whole)
    }

    @Test fun `without WebUntis only the menu counts`() {
        val bare = UiState(session = session(studentId = 0), loadingMensa = false)
        assertTrue(bare.whole)
        assertFalse(bare.copy(loadingMensa = true).whole)
    }

    @Test fun `an error is shown at once`() = assertTrue(UiState(session = session(), error = "!").whole)

    @Test fun `the day shown is the next with dishes, and three of them`() {
        val week = listOf(day(28, past = true), day(29, dishes = 0), day(30, dishes = 5), day(31))
        assertEquals(week[2], week.next())
        assertEquals(listOf("30-0", "30-1", "30-2"), week.next().shown().map { it.id })
        assertNull(emptyList<MensaWeekDay>().next())
        assertEquals(emptyList<Dish>(), null.shown())
    }
}
