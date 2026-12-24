package dev.plattnericus.pokyh.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabTrailTest {
    private val all: (AppTab) -> Boolean = { true }

    @Test
    fun `back goes through the tabs one by one, not straight home`() {
        val trail = Trail.left(Trail.left(emptyList(), AppTab.Home), AppTab.Timetable)
        val (first, rest) = Trail.back(trail, AppTab.Grades, all)!!
        assertEquals(AppTab.Timetable, first)
        val (second, none) = Trail.back(rest, first, all)!!
        assertEquals(AppTab.Home, second)
        assertNull("from the first tab the app closes", Trail.back(none, second, all))
    }

    @Test
    fun `a tab that is gone or already open is passed over`() {
        val trail = listOf(AppTab.Home, AppTab.Grades, AppTab.School)
        assertEquals(AppTab.Home to emptyList<AppTab>(), Trail.back(trail, AppTab.School) { it != AppTab.Grades })
    }

    @Test
    fun `it does not grow forever`() {
        var trail = emptyList<AppTab>()
        repeat(200) { trail = Trail.left(trail, AppTab.entries[it % AppTab.entries.size]) }
        assertEquals(24, trail.size)
        assertEquals(AppTab.entries[199 % AppTab.entries.size], trail.last())
    }
}
