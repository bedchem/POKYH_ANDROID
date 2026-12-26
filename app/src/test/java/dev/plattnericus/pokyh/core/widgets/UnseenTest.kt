package dev.plattnericus.pokyh.core.widgets

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

class UnseenTest {
    @Test
    fun `without the app everything is done at once`() {
        val unseen = Unseen<String>()
        assertEquals(listOf("grades", "overview"), unseen.due(listOf("grades", "overview", "grades")))
        assertEquals(emptyList<String>(), unseen.hidden())
    }

    @Test
    fun `while the app is shown it waits, and is done once`() {
        val unseen = Unseen<String>()
        unseen.shown()
        assertEquals(emptyList<String>(), unseen.due(listOf("grades", "overview")))
        assertEquals(emptyList<String>(), unseen.due(listOf("to-dos", "overview")))
        assertEquals(listOf("grades", "overview", "to-dos"), unseen.hidden())
        assertEquals(emptyList<String>(), unseen.hidden())
    }

    @Test
    fun `once the app is gone it is done at once again`() {
        val unseen = Unseen<String>()
        unseen.shown()
        unseen.hidden()
        assertEquals(listOf("Mensa"), unseen.due(listOf("Mensa")))
    }

    @Test
    fun `what Android asks for waits as well, and only while the app is there`() {
        val unseen = Unseen<String>()
        assertFalse(unseen.holds("grades"))
        unseen.shown()
        assertTrue(unseen.holds("grades"))
        assertTrue(unseen.holds("grades"))
        assertEquals(listOf("grades"), unseen.hidden())
        assertFalse(unseen.holds("grades"))
        assertEquals(emptyList<String>(), unseen.hidden())
    }
}
