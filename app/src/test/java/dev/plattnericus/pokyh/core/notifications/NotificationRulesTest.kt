package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {
    @Test
    fun `one says itself, several come as one, the first look says nothing`() {
        assertEquals(NotificationBatch.Plan.None, NotificationBatch.plan(listOf(1, 2), firstLook = true))
        assertEquals(NotificationBatch.Plan.None, NotificationBatch.plan(emptyList<Int>(), firstLook = false))
        assertEquals(NotificationBatch.Plan.One(7), NotificationBatch.plan(listOf(7), firstLook = false))
        assertEquals(NotificationBatch.Plan.Many(5, listOf(1, 2, 3)), NotificationBatch.plan(listOf(1, 2, 3, 4, 5), firstLook = false))
    }

    @Test
    fun `what was seen is kept, but not for ever`() {
        val old = (1..1000).map { "alt$it" }
        val next = SeenList.next(listOf("neu", "alt5", "neu"), old)
        assertEquals(listOf("neu", "alt5"), next.take(2))
        assertEquals(2 + SeenList.KEPT, next.size)
        assertEquals(next.size, next.toSet().size)
    }

    @Test
    fun `the alarms of a list`() {
        val now = 1_000_000L
        val soon = DueNotice("bald", "Bald", at = now + 3_600_000)
        val later = DueNotice("spaeter", "Später", at = now + 2 * NoticeSchedule.DAY_MS)
        val past = DueNotice("vorbei", "Vorbei", at = now - 1)
        fun keys(due: Boolean, ahead: Boolean) =
            NoticeSchedule.alarms(NotificationKind.Todos, "Anna.M", listOf(soon, later, past), due, ahead, now).map { it.key }
        assertEquals(listOf("todos|anna.m|bald", "todos|anna.m|spaeter"), keys(due = true, ahead = false))
        assertEquals(listOf("todos|anna.m|bald", "todos|anna.m|spaeter", "todos|anna.m|spaeter|before"), keys(due = true, ahead = true))
        assertTrue(keys(due = false, ahead = false).isEmpty())
    }

    @Test
    fun `every kind has its texts in every language`() {
        for (lang in Lang.entries) {
            val t = stringsFor(lang).notify
            for (kind in NotificationKind.entries) {
                assertTrue("$lang $kind", t.title(kind).isNotBlank() && t.hint(kind).isNotBlank())
            }
            assertEquals("A, B", t.andMore("A, B", 0))
            assertTrue(t.andMore("A, B", 2).contains("2"))
        }
        assertEquals(NotificationKind.entries.size, NotificationKind.entries.map { it.wire }.toSet().size)
    }
}
