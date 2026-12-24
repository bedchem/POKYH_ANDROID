package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {
    private fun plan(listed: String, seen: String? = "", shown: String? = null, told: Boolean = false) =
        NoticeMerge.plan(listed.map(Char::toString), seen?.map(Char::toString), shown?.map(Char::toString), told)

    private fun show(ids: String, quiet: Boolean) = NoticeMerge.Plan.Show(ids.map(Char::toString), quiet)

    @Test
    fun `what waits on the screen and what is new become one`() {
        assertEquals(NoticeMerge.Plan.Leave, plan("ab", seen = null))
        assertEquals(show("a", quiet = false), plan("a"))
        assertEquals(NoticeMerge.Plan.Leave, plan("a", seen = "a"))
        // Anna's message still shows and three more come: four in one, never two side by side.
        assertEquals(show("dcba", quiet = false), plan("dcba", seen = "a", shown = "a"))
        // Swiped away before: only the new ones.
        assertEquals(show("b", quiet = false), plan("ba", seen = "a"))
    }

    @Test
    fun `what was read elsewhere leaves the notification without a sound`() {
        assertEquals(show("b", quiet = true), plan("b", seen = "ab", shown = "ab"))
        assertEquals(NoticeMerge.Plan.Cancel, plan("", seen = "ab", shown = "ab"))
        assertEquals(NoticeMerge.Plan.Leave, plan("ab", seen = "ab", shown = "ab"))
    }

    @Test
    fun `a push that rang without names gets them quietly, and nothing rings twice`() {
        assertEquals(show("a", quiet = true), plan("a", shown = "", told = true))
        assertEquals(NoticeMerge.Plan.Leave, plan("a", told = true))
        assertEquals(NoticeMerge.Plan.Cancel, plan("", shown = "", told = true))
        val rang = PushNote(rangAt = 1_000_000)
        assertTrue(rang.coversPush(NotificationKind.Messages, 1_000_000 + 5 * 60_000))
        assertFalse(rang.coversPush(NotificationKind.Messages, 1_000_000 + 8 * 60_000))
        assertTrue(rang.coversPush(NotificationKind.Grades, 1_000_000 + 30 * 60_000))
        assertFalse(PushNote().coversPush(NotificationKind.Grades, 1))
    }

    @Test
    fun `cancelled lessons wait to be switched on`() {
        assertEquals(listOf(NotificationKind.Cancellations), NotificationKind.entries.filterNot { it.onAtFirst })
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
            assertTrue(t.andMore("A, B", 2).contains("2"))
        }
        assertEquals(NotificationKind.entries.size, NotificationKind.entries.map { it.wire }.toSet().size)
    }
}
