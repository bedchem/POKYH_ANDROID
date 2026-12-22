package dev.plattnericus.pokyh.core.checks

import dev.plattnericus.pokyh.data.model.ClassregEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class ClassregWatchTest {
    private fun entry(id: Int, text: String = "Fehlt") =
        ClassregEvent(id = id, subjectName = "Mathe", creatorName = "", createDate = 20261201, eventReasonName = "Grund", categoryName = "Info", text = text, createTime = 0, elementName = "")

    @Test
    fun `the fingerprint is the backend's`() {
        assertEquals("17ddd2753f", ClassregWatch.fingerprint(entry(1)))
    }

    @Test
    fun `the first look only takes stock`() {
        val first = ClassregWatch.compare(null, listOf(entry(1), entry(2)))
        assertEquals(0 to 0, first.added to first.changed)
        assertEquals(listOf(2, 1), first.next.map { it.substringBefore(':').toInt() })
    }

    @Test
    fun `new and rewritten entries count, deleted ones say nothing`() {
        val known = ClassregWatch.compare(null, listOf(entry(1), entry(2))).next
        val next = ClassregWatch.compare(known, listOf(entry(1, "Entschuldigt"), entry(3)))
        assertEquals(1 to 1, next.added to next.changed)
        assertEquals(0 to 0, ClassregWatch.compare(next.next, listOf(entry(3))).let { it.added to it.changed })
    }

    @Test
    fun `unreadable memory and entries without a number are skipped`() {
        val result = ClassregWatch.compare(listOf("kaputt", "5:", ":x"), listOf(entry(0), entry(5)))
        assertEquals(1, result.added)
        assertEquals(1, result.next.size)
    }
}
