package dev.plattnericus.pokyh.ui.clean

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import kotlin.math.min

/** What the mascot says; a new [key] lets the bubble pop up anew, new [words] alone only change it. */
internal class Speech(val key: Any, val words: String)

/** Room above the head, so what is below doesn't move while it talks. */
private const val BADGE_TOP = -12f

/** The clean mascot with its speech bubble beside it, on [width] of the scene's units. */
@Composable
internal fun CleanMascotBeside(look: MascotLook, motionKey: Any, speech: Speech?, width: Float, modifier: Modifier = Modifier) {
    val letters = Lettering.of(LocalContext.current)
    val figure = rememberCleanMascot(look, motionKey, beside = true)
    val x = Mascot.W - 2f
    val bubble = remember(speech?.words, width) { speech?.let { bubbleBeside(it.words, x, 17f, width - Mascot.W - 4, letters) } }
    val since = remember(speech?.key) { System.nanoTime() }
    val top = min(BADGE_TOP, (bubble?.top ?: 0f) - 1.5f)
    val scene = remember(figure, bubble, since) {
        drawing(width, Mascot.H - top, y0 = top) {
            add(figure)
            if (bubble != null) group(motion = popFrom(x + 2, 10.4f), since = since) { add(bubble.nodes) }
        }
    }
    CleanArt(scene, modifier, clip = false)
}

/** The clean mascot in the middle of a [width] × ([top] to its feet) drawing, its words above its head, no line wider than [line]. */
@Composable
internal fun CleanMascotCentered(look: MascotLook, motionKey: Any, speech: Speech?, width: Float, top: Float, line: Float, modifier: Modifier = Modifier) {
    val letters = Lettering.of(LocalContext.current)
    val figure = rememberCleanMascot(look, motionKey, beside = false)
    val signs = look.anger || look.mark != null || look.think
    // The tail ends just over the head, or above the signs when there are any.
    val y = if (signs) -11.5f else -1f
    val bubble = remember(speech?.words, y, line) { speech?.let { bubbleOver(it.words, Mascot.W / 2f, y, line, letters) } }
    val since = remember(speech?.key) { System.nanoTime() }
    val scene = remember(figure, bubble, since) {
        drawing(width, Mascot.H - top, x0 = (Mascot.W - width) / 2, y0 = top) {
            add(figure)
            if (bubble != null) group(motion = popFrom(Mascot.W / 2f, y), since = since) { add(bubble.nodes) }
        }
    }
    CleanArt(scene, modifier, clip = false)
}
