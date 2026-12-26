package dev.plattnericus.pokyh.ui.theme

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableJob

/** The least a screen can show: drawn, but not to be seen. */
internal const val FAINT = 1 / 255f

/**
 * One of every kind of shape the app is made of, too faint to be seen. The first time a phone draws a
 * kind (after an install, after an update) it has to build the program for it, and a weak one loses
 * several pictures over each. So it is done while the logo still stands, and never within a motion.
 * [drawn] is completed when all is.
 *
 * Only what the app really draws: some kinds take longer to build than everything else together.
 */
@Composable
internal fun FirstStrokes(drawn: CompletableJob) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(drawn) {
        // Not in the app's very first pictures: those are to be there quickly.
        repeat(2) { withFrameNanos {} }
        // A few in each picture; what is needed first comes first.
        for (next in 1..STEPS) {
            step = next
            withFrameNanos {}
        }
        withFrameNanos {}
        step = 0
        drawn.complete()
    }
    if (step == 0) return
    val measurer = rememberTextMeasurer()
    val words = remember { measurer.measure("Pokyh", PokyhType.body) }
    val image = remember { ImageBitmap(8, 8) }
    val stencil = remember { ImageBitmap(8, 8, ImageBitmapConfig.Alpha8) }
    // Straight onto the screen, and into a layer (whatever fades as a whole): programs of their own.
    val layered = step % 2 == 0
    Box(
        Modifier
            .size(320.dp)
            .graphicsLayer {
                alpha = FAINT
                compositingStrategy = if (layered) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha
            }
            .drawBehind {
                when (step) {
                    1, 2 -> { shapes(); pictures(words, image, stencil) }
                    3, 4 -> charts()
                    else -> shimmer()
                }
            },
    ) {
        // A shadow does not fade with what throws it: it is faint by its own colour, which phones know from Android 9 on.
        if (step in 3..4 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Box(Modifier.size(64.dp).shadow(6.dp, PokyhShapes.lg, clip = false, ambientColor = Shade, spotColor = Shade))
            Box(Modifier.size(200.dp, 80.dp).shadow(14.dp, PokyhShapes.sheet, clip = false, ambientColor = Shade, spotColor = Shade))
        }
    }
}

private const val STEPS = 5
private val Ink = Color(0xFF5B5BE6)
private val Shade = Color.Black.copy(alpha = 0.03f)

/** Cards, buttons, dots, icons and what the mascot says. */
private fun DrawScope.shapes() {
    val part = Size(size.width * 0.8f, size.height * 0.5f)
    val thin = Stroke(1.dp.toPx())
    val round = CornerRadius(16.dp.toPx())
    drawRect(Ink, size = part)
    drawRoundRect(Ink, size = part, cornerRadius = round)
    drawRoundRect(Ink, size = part, cornerRadius = round, style = thin)
    drawOutline(PokyhShapes.sheet.createOutline(part, layoutDirection, this), Ink)
    drawCircle(Ink, radius = 20.dp.toPx())
    drawCircle(Ink, radius = part.height, style = Stroke(18.dp.toPx()))
    drawLine(Ink, Offset.Zero, Offset(part.width, part.height), 2.dp.toPx(), StrokeCap.Round)
    // As small as an icon and as large as a bubble.
    for (wide in floatArrayOf(24.dp.toPx(), part.width)) drawPath(curve(wide), Ink)
}

private fun DrawScope.pictures(words: TextLayoutResult, image: ImageBitmap, stencil: ImageBitmap) {
    drawImage(image)
    drawImage(image, alpha = 0.5f)
    drawImage(stencil, colorFilter = ColorFilter.tint(Ink))
    drawText(words, Ink)
    scale(1.4f) {
        drawText(words, Ink)
        drawImage(image)
    }
    // A photo in its round frame.
    val middle = Rect(Offset(40.dp.toPx(), 40.dp.toPx()), 40.dp.toPx())
    clipPath(Path().apply { addOval(middle) }) { drawImage(image, dstSize = IntSize(middle.right.toInt(), middle.bottom.toInt()), filterQuality = FilterQuality.Medium) }
    clipPath(Path().apply { addRoundRect(RoundRect(middle, CornerRadius(16.dp.toPx()))) }) { drawImage(image, dstSize = IntSize(middle.right.toInt(), middle.bottom.toInt())) }
}

/** The grades' ring, its curve and the area under it. */
private fun DrawScope.charts() {
    val side = Size(size.width * 0.5f, size.width * 0.5f)
    val at = Offset(24.dp.toPx(), 24.dp.toPx())
    drawArc(Ink, 20f, 100f, useCenter = false, topLeft = at, size = side, style = Stroke(16.dp.toPx()))
    drawArc(Ink, 20f, 200f, useCenter = false, topLeft = at, size = side, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    val line = curve(size.width * 0.8f)
    drawPath(line, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    drawPath(line, Brush.verticalGradient(listOf(Ink.copy(alpha = 0.18f), Ink.copy(alpha = 0f))))
}

/** The light that passes over what still loads. */
private fun DrawScope.shimmer() =
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Ink, Color.Transparent), start = Offset.Zero, end = Offset(size.width, 0f)), size = Size(size.width, 24.dp.toPx()))

private fun curve(wide: Float) = Path().apply {
    moveTo(0f, wide * 0.2f)
    cubicTo(wide * 0.2f, 0f, wide * 0.4f, wide * 0.5f, wide, 0f)
    lineTo(wide * 0.9f, wide * 0.5f)
    cubicTo(wide * 0.6f, wide * 0.2f, wide * 0.3f, wide * 0.6f, 0f, wide * 0.2f)
    close()
}
