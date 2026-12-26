package dev.plattnericus.pokyh.ui.components

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import androidx.compose.foundation.clickable

/** One entry of the `DayKind` config table — icon/color/title/subtitle for a whole special day
 * (holiday, weekend, all-cancelled, all-replacement, full-day event). */
data class SpecialDaySpec(
    val icon: ImageVector,
    val color: Color,
    val title: String,
    val subtitle: String,
    /** The day's pixel scene (the web's `SpecialDayCard`); without one, the glyph in its disc. */
    val sprite: dev.plattnericus.pokyh.ui.pixel.PixelSprite? = null,
)

/**
 * Shown instead of a lesson list when a whole day has no normal lessons.
 *
 * Deliberately the same layout as an empty state (tinted glyph disc, title, one line) on a
 * flat tinted panel rather than a card: it isn't content, it's the absence of content, and
 * giving it a real card's elevation would make an empty day look like the most important object
 * on the screen. It used to be a dashed outline, which was the only dashed border in the app.
 *
 * **No coloured plate by default.** A tinted panel behind it — even at 7% — turns "no lessons
 * here" into a warning wherever it is only part of a screen. [plate] switches it on for the one
 * place where the block *is* the whole day: a day in the week grid, or the day-mode card. There it
 * fills its day in the day's own colour with a matching outline — red for Entfall, orange for
 * Ferien — so the day reads as one block at a glance, like a cancelled lesson does.
 */
@Composable
fun SpecialDayCard(
    spec: SpecialDaySpec,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    /** How much larger the words are in a wide column of the grid. */
    letters: Float = 1f,
    plate: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val isDark = PokyhTheme.colors.isDark
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(if (compact) PokyhShapes.xs else PokyhShapes.xxl).clickable(onClick = onClick) else Modifier)
            .let { if (!compact) it.height(340.dp) else it }
            .then(
                if (plate) {
                    Modifier
                        .clip(PokyhShapes.xs)
                        // On the page's own colour, so the grid's lines stop at its edge.
                        .background(spec.color.copy(alpha = if (isDark) 0.20f else 0.12f).compositeOver(PokyhTheme.colors.bg), PokyhShapes.xs)
                        .border(1.5.dp, spec.color.copy(alpha = if (isDark) 0.60f else 0.45f), PokyhShapes.xs)
                } else {
                    Modifier
                },
            )
            .padding(if (compact) PokyhSpacing.xs else PokyhSpacing.card),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) PokyhSpacing.sm else PokyhSpacing.lg),
        ) {
            if (spec.sprite != null) {
                // As on the web: min(80px, 85%) in a week-grid column, min(120px, 80%) on its own.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val w = if (compact) minOf(80.dp, maxWidth * 0.85f) else minOf(120.dp, maxWidth * 0.8f)
                    PixelSpriteArt(spec.sprite, width = w)
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(if (compact) 30.dp else 72.dp)
                        .background(spec.color.copy(alpha = 0.14f), PokyhShapes.pill),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = spec.color,
                        modifier = Modifier.size(if (compact) 16.dp else 32.dp),
                    )
                }
            }
            if (compact) {
                // A column of the grid is narrower than some words: smaller there, never broken inside one.
                PokyhFittedText(spec.title, PokyhType.caption.let { it.copy(textAlign = TextAlign.Center, fontSize = it.fontSize * letters, lineHeight = it.lineHeight * letters) }, maxLines = 2, minScale = 0.7f)
                PokyhFittedText(spec.subtitle, PokyhType.caption2.let { it.copy(textAlign = TextAlign.Center, fontSize = it.fontSize * letters, lineHeight = it.lineHeight * letters) }, color = PokyhTheme.colors.textSecondary, maxLines = 2, minScale = 0.7f)
            } else {
                Text(spec.title, style = PokyhType.title2, color = PokyhTheme.colors.textPrimary, textAlign = TextAlign.Center)
                Text(spec.subtitle, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center)
            }
        }
    }
}
