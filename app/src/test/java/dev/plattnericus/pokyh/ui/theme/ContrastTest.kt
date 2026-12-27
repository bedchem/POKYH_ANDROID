package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Status colours as small words: readable on the cards, and moved no further than that takes. */
class ContrastTest {
    private val status = listOf(Brand.success, Brand.warning, Brand.danger, Brand.orange)

    @Test
    fun `every status colour reads on the cards of both themes`() {
        for (colors in listOf(LightPokyhColors, DarkPokyhColors)) for (c in status) {
            for (ground in listOf(colors.card, colors.nested)) {
                val ratio = Contrast.ratio(Contrast.legible(c, colors.isDark), ground)
                assertTrue("$c on $ground: $ratio", ratio >= 4.5)
            }
        }
    }

    @Test
    fun `the red words of the palette read as well`() {
        for (colors in listOf(LightPokyhColors, DarkPokyhColors)) assertTrue(Contrast.ratio(colors.dangerText, colors.card) >= 4.5)
    }

    @Test
    fun `what reads already stays as it is`() {
        val ink = Color(0xFF17181C)
        assertEquals(ink, Contrast.legible(ink, dark = false))
        assertEquals(Color.White, Contrast.legible(Color.White, dark = true))
        assertEquals(Brand.warning, Contrast.legible(Brand.warning, dark = true))
    }

    @Test
    fun `black on white is as far as it goes`() = assertEquals(21.0, Contrast.ratio(Color.Black, Color.White), 0.01)
}
