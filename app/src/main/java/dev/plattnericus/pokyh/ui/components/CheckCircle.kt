package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.pressable

/** The to-do's circle: ticked off, it fills and the tick draws itself. Same size as the icons it replaces. */
@Composable
fun CheckCircle(checked: Boolean, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val haptics = dev.plattnericus.pokyh.ui.theme.rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(PokyhMotion.durationStandard, easing = PokyhMotion.easeOut),
        label = "checkCircle",
    )
    Box(
        modifier
            .size(32.dp)
            .pressable(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) { if (!checked) haptics.done(); onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val tick = remember { Path() }
        val drawn = remember { Path() }
        val measure = remember { PathMeasure() }
        Canvas(Modifier.size(24.dp)) {
            // The icons' own 256 grid.
            val u = size.width / 256f
            drawCircle(colors.textTertiary.copy(alpha = 1f - progress), radius = 96 * u, style = Stroke(16 * u))
            if (progress <= 0f) return@Canvas
            drawCircle(Brand.success.copy(alpha = progress), radius = 104 * u * (0.6f + 0.4f * progress))
            tick.rewind()
            tick.moveTo(88 * u, 132 * u)
            tick.lineTo(114 * u, 158 * u)
            tick.lineTo(170 * u, 102 * u)
            measure.setPath(tick, false)
            drawn.rewind()
            measure.getSegment(0f, measure.length * progress, drawn, true)
            drawPath(drawn, colors.card, style = Stroke(16 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Strikes a text through from its first word to its last, line by line, as far as [progress]. */
fun Modifier.strikeThrough(layout: () -> TextLayoutResult?, color: () -> Color, progress: () -> Float): Modifier = drawWithContent {
    drawContent()
    val text = layout() ?: return@drawWithContent
    val share = progress()
    if (share <= 0f) return@drawWithContent
    val widths = (0 until text.lineCount).map { text.getLineRight(it) - text.getLineLeft(it) }
    var left = widths.sum() * share
    val rise = text.layoutInput.style.fontSize.toPx() * 0.28f
    widths.forEachIndexed { line, width ->
        if (left <= 0f) return@forEachIndexed
        val y = text.getLineBaseline(line) - rise
        val x = text.getLineLeft(line)
        drawLine(color(), Offset(x, y), Offset(x + minOf(width, left), y), strokeWidth = 1.2.dp.toPx())
        left -= width
    }
}
