package dev.plattnericus.pokyh.ui.reminders

import dev.plattnericus.pokyh.data.model.ApiReminder
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class VisibleRemindersTest {
    private fun reminder(id: String, by: String, hours: Long) = ApiReminder(
        id = id, classId = "4a", title = id, body = "", remindAt = Instant.now().plusSeconds(hours * 3600).toString(),
        createdBy = by, createdByName = by, createdByUsername = by, createdAt = "",
    )

    private val list = listOf(reminder("late", "kim", 48), reminder("soon", "tom", 1), reminder("due", "kim", -2), reminder("gone", "tom", -30))

    @Test
    fun `next first, and nothing that was due more than a day ago`() =
        assertEquals(listOf("due", "soon", "late"), visibleReminders(list).map { it.id })

    @Test
    fun `nothing of a blocked person`() =
        assertEquals(listOf("soon"), visibleReminders(list, blocked = setOf("kim")).map { it.id })
}
