package dev.plattnericus.pokyh.ui.mensa

import org.junit.Assert.assertEquals
import org.junit.Test

/** How many cards of the canteen's plan stand beside each other. */
class PlanColumnsTest {
    @Test
    fun `one card per row on phones and small foldables`() {
        listOf(320, 360, 411, 599).forEach { assertEquals("$it dp", 1, planColumns(it, rail = false)) }
        assertEquals(1, planColumns(673, rail = true))
    }

    @Test
    fun `two on an upright tablet and a phone on its side`() {
        assertEquals(2, planColumns(800, rail = true))
        assertEquals(2, planColumns(914, rail = true))
    }

    @Test
    fun `three where the window is wide, never more`() {
        assertEquals(3, planColumns(1280, rail = true))
        assertEquals(3, planColumns(2560, rail = true))
    }

    @Test
    fun `no card is narrower than 320 dp once there are two`() {
        for (w in 320..2000) for (rail in listOf(false, true)) {
            val n = planColumns(w, rail)
            if (n > 1) assert((minOf(w - if (rail) 100 else 0, 1240) - 40 - 12 * (n - 1)) / n >= 320) { "$w dp, $n columns" }
        }
    }
}
