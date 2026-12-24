package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.core.notifications.NotificationKind.Cancellations
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Classreg
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Comments
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Grades
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Likes
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Messages
import dev.plattnericus.pokyh.core.notifications.NotificationKind.News
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Reminders
import dev.plattnericus.pokyh.core.notifications.NotificationKind.Todos
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticePagesTest {
    private fun page(pattern: String, vararg values: Pair<String, String>) = NoticePages.page(pattern) { mapOf(*values)[it] }

    @Test
    fun `a page's address has its values and nothing after the question mark`() {
        assertEquals("reminders/r1", page(PokyhDestinations.REMINDER_DETAIL, "reminderId" to "r1"))
        assertEquals("grades/7", page(PokyhDestinations.GRADE_SUBJECT, "subjectId" to "7", "year" to "2026"))
        assertEquals("messages/{id}", page(PokyhDestinations.MESSAGE_DETAIL))
        assertEquals("todos", page(PokyhDestinations.TODOS))
    }

    @Test
    fun `every kind goes on its own page`() {
        val pages = mapOf(
            Messages to "messages", Grades to "grades", Classreg to "classreg_events", Cancellations to "timetable",
            Todos to "todos", Reminders to "reminders", Comments to "reminders/r1", Likes to "mensa/d1", News to "home",
        )
        assertEquals(NotificationKind.entries.toSet(), pages.keys)
        for ((kind, page) in pages) {
            assertTrue("$kind", NoticePages.clears(page, kind, page))
            if (kind != News) assertFalse("$kind elsewhere", NoticePages.clears("settings", kind, page))
        }
    }

    @Test
    fun `only the reminder or the thread that is open`() {
        assertTrue(NoticePages.clears("reminders/r1", Reminders, "reminders/r1"))
        assertFalse(NoticePages.clears("reminders/r2", Reminders, "reminders/r1"))
        assertFalse(NoticePages.clears("reminders", Comments, "reminders/r1"))
        assertFalse(NoticePages.clears("mensa/d2", Likes, "mensa/d1"))
        assertTrue(NoticePages.clears("grades/7", Grades, "grades/7?year=2026"))
        // Shown by a version that didn't note where it leads.
        assertFalse(NoticePages.clears("reminders/r1", Reminders, null))
        assertTrue(NoticePages.clears("reminders", Reminders, null))
    }

    @Test
    fun `what the team wrote is not over because the app was opened`() {
        assertFalse(NoticePages.clears("home", null, "home"))
        assertFalse(NoticePages.clears("home", Comments, "home"))
        assertTrue(NoticePages.clears("mensa-chat", null, "mensa-chat"))
    }
}
