package dev.plattnericus.pokyh.core.util

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** An app that stays open notices the new day and the new school week. */
class SchoolDayTest {
    private fun at(text: String) = SchoolDay.now(LocalDateTime.parse(text))

    @Test fun `the same all day long`() = assertEquals(at("2026-12-15T00:00"), at("2026-12-15T23:59"))

    @Test fun `midnight is another day of the same week`() {
        assertNotEquals(at("2026-12-15T23:59"), at("2026-12-16T00:00"))
        assertEquals(at("2026-12-15T23:59").week, at("2026-12-16T00:00").week)
    }

    @Test fun `the week changes on Saturday evening, not at midnight on Monday`() {
        assertEquals("2026-12-14", at("2026-12-19T16:59").week.toString())
        assertEquals("2026-12-21", at("2026-12-19T17:00").week.toString())
        assertEquals(at("2026-12-20T23:59").week, at("2026-12-21T00:00").week)
    }
}
