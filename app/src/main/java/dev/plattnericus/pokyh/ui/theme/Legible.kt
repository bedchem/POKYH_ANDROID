package dev.plattnericus.pokyh.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Colours that have to be read. The brand's amber, green and red are made for bars and dots; as small
// words on the light cards they are far below the 4.5:1 text needs. Here they keep their hue and move
// only as far as it takes. Red words have a token of their own: PokyhColors.dangerText.

/** Contrast in linear light, after WCAG 2. The same rule and numbers as iOS (Theme/Legible.swift). */
internal object Contrast {
    private const val LEAST = 4.5

    private fun linear(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    private fun encoded(v: Double): Float = (if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055).toFloat().coerceIn(0f, 1f)

    fun luminance(c: Color): Double = 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)

    fun ratio(a: Color, b: Color): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** Darker or lighter until it reads on the cards, also on a light wash of itself (a chip). */
    fun legible(c: Color, dark: Boolean): Color {
        val now = luminance(c)
        fun map(change: (Double) -> Double) = Color(encoded(change(linear(c.red))), encoded(change(linear(c.green))), encoded(change(linear(c.blue))), c.alpha)
        if (dark) {
            val wanted = (0.035 + 0.05) * LEAST - 0.05
            if (now >= wanted) return c
            val t = (wanted - now) / (1 - now)
            return map { it + (1 - it) * t }
        }
        val wanted = (0.8 + 0.05) / LEAST - 0.05
        if (now <= wanted) return c
        return map { it * wanted / now }
    }
}

/** This colour as small text in the theme shown. */
val Color.legible: Color
    @Composable get() = Contrast.legible(this, PokyhTheme.colors.isDark)
