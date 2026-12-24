package dev.plattnericus.pokyh.core.art

import dev.plattnericus.pokyh.core.art.ArtStyle.Clean
import dev.plattnericus.pokyh.core.art.ArtStyle.Pixel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who gets which style (the website's tests/art-choice.test.mjs, and several accounts on one phone). */
class ArtStyleTest {
    @Test
    fun `the own choice wins over the default, either way round`() {
        assertEquals(Pixel, artShown(Pixel, Clean))
        assertEquals(Clean, artShown(Clean, Pixel))
    }

    @Test
    fun `whoever never chose follows the default, also when it changes`() {
        assertEquals(Clean, ArtMemory(site = Clean).shown("anna"))
        assertEquals(Pixel, ArtMemory(site = Pixel).shown("anna"))
        assertEquals(Clean, ArtMemory(site = Pixel).copy(site = Clean).shown("anna"))
    }

    @Test
    fun `an account that never chose is not given the default as its choice`() {
        val memory = ArtMemory(site = Clean).heard("anna", null)
        assertNull(memory.ownOf("anna"))
        assertEquals(Pixel, memory.copy(site = Pixel).shown("anna"))
    }

    @Test
    fun `until the default was heard of it is the clean style`() {
        assertEquals(Clean, ArtMemory().shown(null))
        assertEquals(Clean, artShown(null, null))
    }

    @Test
    fun `the settings show the default first`() {
        assertEquals(listOf(Clean, Pixel), artOrder(Clean))
        assertEquals(listOf(Pixel, Clean), artOrder(Pixel))
    }

    @Test
    fun `each account on the phone has its own`() {
        val memory = ArtMemory(site = Clean).chosen("Anna", Pixel).sent("anna")
        assertEquals(Pixel, memory.shown("anna"))
        assertEquals(Clean, memory.shown("ben"))
        assertEquals(Clean, memory.shown(null))
    }

    @Test
    fun `a choice the account has not heard of yet stays`() {
        val waiting = ArtMemory(site = Clean).chosen("anna", Pixel)
        assertTrue(waiting.waiting("anna"))
        assertEquals(Pixel, waiting.heard("anna", Clean).shown("anna"))
        assertEquals(Pixel, waiting.heard("anna", null).shown("anna"))
        assertEquals(Clean, waiting.sent("anna").heard("anna", null).shown("anna"))
    }

    @Test
    fun `an account that leaves the phone takes its choice along`() {
        val memory = ArtMemory(site = Clean).chosen("anna", Pixel).forgotten("anna")
        assertEquals(ArtMemory(site = Clean), memory)
        assertFalse(memory.waiting("anna"))
    }

    @Test
    fun `only the two styles count, and what is kept is read back`() {
        assertEquals(Clean, ArtStyle.of("clean"))
        assertNull(ArtStyle.of("oil"))
        assertNull(ArtStyle.of(null))
        val memory = ArtMemory(site = Clean).chosen("anna", Pixel)
        assertEquals(memory, Json.decodeFromString(ArtMemory.serializer(), Json.encodeToString(ArtMemory.serializer(), memory)))
    }
}
