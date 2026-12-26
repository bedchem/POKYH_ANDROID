package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import dev.plattnericus.pokyh.ui.theme.pressable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.insetSurface

/**
 * The one segmented control: a pill track in POKYH's pastel with the selected segment lifted out of
 * it, white, the way a physical switch sits proud of its groove.
 *
 * Selection is marked by *surface*, not by an accent fill — a solid accent segment reads as the
 * primary action of the screen, which a view switcher isn't, and it fights whatever real primary
 * action the screen has. The accent stays in the label. The lifted segment is one piece that glides
 * to the choice made.
 *
 * This unified two divergent implementations: Timetable's stock Material `SegmentedButtonRow`
 * and Messages' hand-rolled folder switcher.
 */
@Composable
fun <T> PokyhSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = PokyhTheme.colors
    val haptics = rememberHaptics()
    val track = if (colors.isDark) colors.cardAlt else PokyhDecorative.periwinkle(false).fill
    val at = animateFloatAsState(
        targetValue = options.indexOf(selected).coerceAtLeast(0).toFloat(),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 600f),
        label = "segmentAt",
    )
    val gap = 2.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .insetSurface(PokyhShapes.pill, track)
            .padding(4.dp)
            .drawBehind {
                if (options.isEmpty()) return@drawBehind
                val space = gap.toPx()
                val width = (size.width - space * (options.size - 1)) / options.size
                val corner = CornerRadius(size.height / 2)
                val x = (width + space) * at.value
                drawRoundRect(Color.Black.copy(alpha = 0.06f), Offset(x, 1.dp.toPx()), Size(width, size.height), corner)
                drawRoundRect(colors.surface, Offset(x, 0f), Size(width, size.height), corner)
            },
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val interactionSource = remember { MutableInteractionSource() }
            val labelColor = animateColorAsState(
                targetValue = if (isSelected) colors.accentText else colors.textSecondary,
                animationSpec = tween(PokyhMotion.durationFast),
                label = "segmentLabel",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(PokyhShapes.pill)
                    .selectable(
                        selected = isSelected,
                        onClick = { if (!isSelected) { haptics.picked(); onSelect(option) } },
                        role = Role.Tab,
                        interactionSource = interactionSource,
                        indication = null,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PokyhFittedText(
                    text = label(option),
                    // One weight for all: a word that grows bolder as it is chosen jumps.
                    style = PokyhType.footnote.semibold(),
                    ink = { labelColor.value },
                    maxLines = 1,
                    modifier = Modifier.pressable(interactionSource).padding(horizontal = PokyhSpacing.xs),
                )
            }
        }
    }
}

