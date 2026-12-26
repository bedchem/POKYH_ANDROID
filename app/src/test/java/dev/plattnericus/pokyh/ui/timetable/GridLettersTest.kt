package dev.plattnericus.pokyh.ui.timetable

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The timetable's letters grow with the grid, and never past what a lesson can hold. */
class GridLettersTest {
    @Test
    fun `phones keep the plain size however tall a lesson is`() {
        for (width in listOf(320f, 360f, 411f, 480f)) assertEquals(1f, letters(lettersAtMost(width), lesson = 200f), 0f)
    }

    @Test
    fun `a tablet's are larger, a large one's not smaller than a small one's`() {
        val sizes = listOf(600f, 673f, 800f, 1000f, 1240f).map { lettersAtMost(it) }
        assertTrue(sizes.first() >= 1.3f)
        assertEquals(sizes.sorted(), sizes)
        assertTrue(sizes.last() <= 1.6f)
    }

    @Test
    fun `a low window keeps them as small as its lessons need`() {
        // A tablet on its side, a phone on its side, and one with large system letters.
        assertEquals(43f / 32f, letters(1.6f, lesson = 43f), 0.001f)
        assertEquals(1f, letters(1.6f, lesson = 25f), 0f)
        assertEquals(1.5f, letters(1.6f, lesson = 62.4f, letters = 1.3f), 0.001f)
    }
}
