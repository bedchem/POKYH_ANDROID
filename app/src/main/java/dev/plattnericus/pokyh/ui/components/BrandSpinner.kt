package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.ownLayer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The waiting state: a single arc sweeping a full circle.
 *
 * Material's [androidx.compose.material3.CircularProgressIndicator] is a hard blue ring that
 * belongs to a different app's design language — it is the one Material component that shows
 * through POKYH's own surfaces and reads as unfinished. This is the same idea in the brand's
 * terms: a soft track at low opacity so the shape is there even at the start of the sweep, and
 * one rounded arc travelling around it.
 */
@Composable
fun BrandSpinner(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 3.dp,
) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "angle",
    )
    // A sweep that breathes between a short arc and most of the ring, so the motion reads as
    // progress rather than as a rigid shape being spun.
    val sweep by transition.animateFloat(
        initialValue = 30f,
        targetValue = 260f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sweep",
    )
    Canvas(modifier.ownLayer()) {
        val stroke = strokeWidth.toPx()
        val inset = stroke / 2f
        val diameter = size.minDimension - stroke
        drawCircle(
            color = color.copy(alpha = 0.18f),
            radius = diameter / 2f,
            style = Stroke(width = stroke),
        )
        rotate(angle) {
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(diameter, diameter),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}
