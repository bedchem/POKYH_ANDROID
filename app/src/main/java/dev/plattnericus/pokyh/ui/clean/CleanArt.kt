package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.ui.theme.untilSlowFrame
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.ownLayer
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

/** What a [CleanArt] keeps from one frame to the next. */
private class Pace {
    /** When the drawing looks different next (nanoseconds): until then no frame is needed. */
    var next = 0L
    /** No frame is coming by itself. */
    var asleep = true
    /** Pixels to a unit in the last frame, and the size its parts were painted in. */
    var scale = 0f
    var painted = 0f

    /** The size to paint the parts in: while the drawing grows or shrinks they are only stretched, and painted anew once it stands. */
    fun sizeFor(now: Float): Float {
        val stretched = !asleep && painted > 0f && now != scale && now / painted in 0.5f..2f
        scale = now
        if (!stretched) painted = now
        return painted
    }
}

/**
 * Draws a clean drawing, scaled to the space given and centred in it, its parts gliding: the
 * counterpart of [dev.plattnericus.pokyh.ui.pixel.PixelArt]. The width decides the size, the height
 * follows unless [keepAspect] is off. While nothing in it moves no frame is drawn.
 */
@Composable
internal fun CleanArt(
    drawing: Drawing,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    clip: Boolean = true,
    keepAspect: Boolean = true,
    animate: Boolean = true,
    /** It only moves slowly: every other frame is enough, and leaves the phone the rest for what it does. */
    slow: Boolean = false,
) {
    val dark = PokyhTheme.colors.isDark
    val running = animate && !rememberReducedMotion()
    val began = remember { System.nanoTime() }
    val clock = remember { mutableLongStateOf(began) }
    val pace = remember { Pace() }
    val painter = remember(dark) { CleanPainter(dark, pictures = true) }

    if (running) {
        // Anew for each new look: what it changed may have to glide there.
        LaunchedEffect(drawing) {
            pace.next = 0L
            pace.asleep = false
            try {
                while (true) {
                    val now = withFrameNanos { it }
                    val wait = pace.next - now
                    if (wait < NAP) {
                        clock.longValue = now
                        if (slow) untilSlowFrame(now)
                    } else {
                        pace.asleep = true
                        if (pace.next == Long.MAX_VALUE) break
                        delay((wait - NAP / 2) / 1_000_000)
                        pace.next = 0L
                        pace.asleep = false
                    }
                }
            } finally {
                pace.asleep = true
            }
        }
    }

    val semantics = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    val sized = if (keepAspect) modifier.aspectRatio(drawing.w / drawing.h) else modifier
    Canvas((if (running) sized.ownLayer() else sized).then(semantics)) {
        val now = clock.longValue
        val s = min(size.width / drawing.w, size.height / drawing.h)
        if (s <= 0f) return@Canvas
        // The origin on a whole pixel, so what stands still lies on the screen's own pixels.
        val ox = ((size.width - drawing.w * s) / 2 - drawing.x0 * s).roundToInt().toFloat()
        val oy = ((size.height - drawing.h * s) / 2 - drawing.y0 * s).roundToInt().toFloat()
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            val save = canvas.save()
            if (clip) {
                val x = ox + drawing.x0 * s
                val y = oy + drawing.y0 * s
                canvas.clipRect(x, y, x + drawing.w * s, y + drawing.h * s)
            }
            canvas.translate(ox, oy)
            canvas.scale(s, s)
            pace.next = painter.draw(canvas, drawing.nodes, pace.sizeFor(s), now, began, still = !running)
            canvas.restoreToCount(save)
        }
    }
}

/** A wait worth sleeping through, in nanoseconds. */
private const val NAP = 60_000_000L
