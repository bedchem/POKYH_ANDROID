package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// The web's Mensa pages stand in their own palette (pokyh-frontend app/globals.css, `.site` and
// `.dark .site`), value for value; the app frame around them keeps the app's.

/** The neutrals of the web's `.site`, for [ProvidePokyhColors]. */
fun sitePalette(isDark: Boolean): PokyhColors = if (isDark) {
    DarkPokyhColors.copy(
        bg = Color(0xFF121215),
        surface = Color(0xFF1B1B20),
        card = Color(0xFF1B1B20),
        cardAlt = Color(0xFF232329),
        line = Color(0xFF2B2B31),
        separator = Color(0xFF212126),
        textPrimary = Color(0xFFF2F2F4),
        textSecondary = Color(0xFFABABB2),
        textTertiary = Color(0xFF8A8A91),
        accentText = Color(0xFF9B9DFA),
    )
} else {
    LightPokyhColors.copy(
        bg = Color(0xFFF5F2ED),
        surface = Color.White,
        card = Color.White,
        cardAlt = Color(0xFFEBE6DE),
        line = Color(0xFFE2DCD2),
        separator = Color(0xFFECE7DF),
        textPrimary = Color(0xFF1C1A17),
        textSecondary = Color(0xFF625B52),
        textTertiary = Color(0xFF6C665D),
        accentText = Color(0xFF4F46E5),
    )
}

/** The category tones of the web's `.site`. */
object SiteTones {
    fun periwinkle(isDark: Boolean) =
        if (isDark) DecorativeTone(Color(0xFF26254F), Color(0xFFC9C7F8)) else DecorativeTone(Color(0xFFDEDDFB), Color(0xFF4A46A6))

    fun butter(isDark: Boolean) =
        if (isDark) DecorativeTone(Color(0xFF382F14), Color(0xFFEFDB9E)) else DecorativeTone(Color(0xFFF7E7AC), Color(0xFF6E5112))

    fun sage(isDark: Boolean) =
        if (isDark) DecorativeTone(Color(0xFF1D2C1A), Color(0xFFB9D4B2)) else DecorativeTone(Color(0xFFD5E4D0), Color(0xFF3E5D39))

    fun blush(isDark: Boolean) =
        if (isDark) DecorativeTone(Color(0xFF3D221D), Color(0xFFF2C6BD)) else DecorativeTone(Color(0xFFF7D9D3), Color(0xFF8A4237))

    /** In the web's order (components/ui/CommentSection.tsx, `TONES`). */
    fun all(isDark: Boolean) = listOf(periwinkle(isDark), butter(isDark), sage(isDark), blush(isDark))
}

/**
 * A text set as the browser sets it: [size] px, [line] times that for the line, the text in the
 * middle of it (Compose otherwise cuts the space above the first and below the last line).
 */
fun webText(size: Float, line: Float = 1.5f, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f, tabular: Boolean = false): TextStyle =
    PokyhType.body.copy(
        fontSize = size.sp,
        lineHeight = (size * line).sp,
        fontWeight = weight,
        letterSpacing = tracking.em,
        fontFeatureSettings = if (tabular) "tnum" else null,
        lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.None),
    )
