package dev.plattnericus.pokyh.ui.recap

import dev.plattnericus.pokyh.ui.theme.ownLayer
import dev.plattnericus.pokyh.ui.theme.aroundCircle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.LocalArtStyle
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Mood
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.Drawing
import dev.plattnericus.pokyh.ui.clean.Lettering
import dev.plattnericus.pokyh.ui.clean.Worn
import dev.plattnericus.pokyh.ui.clean.pathOf
import dev.plattnericus.pokyh.ui.clean.rememberCleanMascot
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.Mascot.Eyes
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.MascotMotion
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// The recap in the clean art style (the website's recap.module.css, "The clean art style"): the same
// story without a pixel — round corners instead of steps, stars and hearts drawn, round letters
// (drawnFont.ts), the drawn mascot with what it wears, and nothing moves in jumps.

@Composable
internal fun isClean() = LocalArtStyle.current == ArtStyle.Clean

/** The corners of the story's boxes: cut in steps of [px], or round. */
@Composable
internal fun storyCorners(px: Dp, round: Dp = px * 4): Shape = if (isClean()) RoundedCornerShape(round) else PixelCut(px)

// ── Pictures ────────────────────────────────────────────────────────────────

/**
 * A small drawing painted once, then only moved and faded: cheap, and smooth — the hardware canvas
 * draws the edge of a hollow shape (a star, a heart, a letter) in steps. [x], [y]: where its corner
 * lies from the drawing's own origin, in dp.
 */
internal class Picture(private val image: ImageBitmap, private val x: Float, private val y: Float) {
    /** With its origin at (x, y), in a scope scaled to dp. */
    fun DrawScope.at(x: Float, y: Float, alpha: Float = 1f) {
        val pixel = 1 / density
        withTransform({ translate(x + this@Picture.x, y + this@Picture.y); scale(pixel, pixel, Offset.Zero) }) {
            drawImage(image, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

/** Paints a [Picture] [w] by [h] dp large, with [pad] more on each side for what sticks out. */
internal fun picture(density: Float, w: Float, h: Float, pad: Float = 1f, draw: DrawScope.() -> Unit): Picture {
    val size = Size(ceil((w + 2 * pad) * density), ceil((h + 2 * pad) * density))
    val image = ImageBitmap(max(1, size.width.toInt()), max(1, size.height.toInt()))
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), size) {
        withTransform({ scale(density, density, Offset.Zero); translate(pad, pad) }) { draw() }
    }
    return Picture(image, -pad, -pad)
}

// ── Lettering (drawnFont.ts) ────────────────────────────────────────────────

/**
 * The round letters, measured as the pixel font is: a capital is seven units high, so what is set in
 * one can be set in the other. Small letters stay small, and lines stand further apart for their tails.
 */
internal class DrawnFont(private val letters: Lettering) {
    fun width(text: String) = letters.width(text) * EM

    /** One line with its top at (x, y). */
    fun line(text: String, x: Float, y: Float, size: Float) = letters.path(text, x, y + CAP * size, size * EM)

    /** A text broken into lines of at most [max] units (a longer word keeps its own line). */
    fun lines(text: String, max: Float): List<String> {
        val lines = ArrayList<String>()
        for (paragraph in text.split("\n")) {
            var line = ""
            for (word in paragraph.split(SPACES).filter { it.isNotEmpty() }) {
                val next = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && width(next) > max) { lines += line; line = word } else line = next
            }
            lines += line
        }
        return lines
    }

    /** A line cut to [max] units with "...", if it is longer. */
    fun clip(text: String, max: Float): String {
        if (width(text) <= max) return text
        var t = text
        while (t.length > 1 && width("$t...") > max) t = t.dropLast(1)
        return "${t.trimEnd()}..."
    }

    companion object {
        /** A capital's height, and the space between two lines. */
        const val CAP = 7f
        const val GAP = 4.5f
        /** The size of the type whose capitals are seven units high. */
        private const val EM = 10f
        private val SPACES = Regex("\\s+")
    }
}

/** The recap's lettering on its own: [size] dp per unit at most and as small as [min] to fit [width]. */
@Composable
internal fun DrawnText(text: String, size: Float, color: Color, modifier: Modifier, min: Float, width: Dp?) {
    val context = LocalContext.current
    val font = remember { DrawnFont(Lettering.of(context)) }
    val w = remember(text) { font.width(text) }
    var s = size
    if (width != null) while (s > min && w * s > width.value) s -= 1f
    val density = LocalDensity.current.density
    // Room round it for the dots of Ä and the tail of g.
    val picture = remember(text, s, color, density) {
        val path = font.line(text, 0f, 0f, s).asComposePath()
        picture(density, w * s, DrawnFont.CAP * s, pad = 4 * s) { drawPath(path, color) }
    }
    Canvas(modifier.requiredSize((w * s).dp, (DrawnFont.CAP * s).dp).semantics { contentDescription = text }) {
        scale(density, density, pivot = Offset.Zero) { with(picture) { at(0f, 0f) } }
    }
}

// ── The mascot's reactions (reactions.ts) ───────────────────────────────────

/** What it wears and how often it does its first motion again; its look is [lookOf]'s but for what only the drawn one can. */
private class Reaction(val look: MascotLook, val wear: Worn? = null, val repeat: Long? = null)

private fun reactionOf(mood: Mood): Reaction {
    val look = lookOf(mood)
    fun eyes(eyes: Eyes) = look.copy(pose = look.pose.copy(eyes = eyes))
    return when (mood) {
        // Not one hour missed: star eyes, the crown, a somersault.
        Mood.Legend -> Reaction(eyes(Eyes.Stars).copy(motion = MascotMotion.Flip), Worn.Crown, 3400)
        Mood.Great -> Reaction(look, repeat = 2600)
        Mood.Worried -> Reaction(look, repeat = 2400)
        Mood.Alarm -> Reaction(look, repeat = 1600)
        Mood.Proud -> Reaction(look, Worn.GradCap, 3000)
        Mood.Love -> Reaction(eyes(Eyes.Hearts))
        Mood.Party -> Reaction(look, Worn.PartyHat, 2600)
        Mood.Cool -> Reaction(look, Worn.Shades)
        Mood.Zap -> Reaction(look.copy(zap = true))
        Mood.Night -> Reaction(look, Worn.Headphones)
        Mood.Cheer -> Reaction(look, repeat = 3000)
        else -> Reaction(look)
    }
}

/** Motions that keep going by themselves; the others play once. */
private val ONGOING = setOf(MascotMotion.Bob, MascotMotion.Fume, MascotMotion.Buzz)

/** The mascot as it reacts: its first motion, then calm, the first one again now and then. */
@Composable
internal fun CleanBuddy(mood: Mood, id: String, modifier: Modifier = Modifier) {
    val reaction = remember(mood) { reactionOf(mood) }
    val first = reaction.look.motion
    val phase by produceState(0 to true, id, mood) {
        if (first in ONGOING) return@produceState
        delay(1100)
        value = 0 to false
        val every = reaction.repeat ?: return@produceState
        delay(every - 1100)
        var n = 1
        while (true) {
            value = n to true
            delay(1000)
            value = n to false
            delay(every - 1000)
            n++
        }
    }
    val (n, moving) = phase
    val look = remember(reaction, moving) { if (moving) reaction.look else reaction.look.copy(motion = MascotMotion.Bob) }
    val figure = rememberCleanMascot(look, "$id:$mood:$n", beside = false, wear = reaction.wear)
    CleanArt(remember(figure) { Drawing(Mascot.W + 12f, Mascot.H + 18f, figure, x0 = -6f, y0 = -18f) }, modifier, clip = false)
}

// ── What flies about ────────────────────────────────────────────────────────

private val FOUR_POINTS = pathOf("M12 1C13 8 16 11 23 12C16 13 13 16 12 23C11 16 8 13 1 12C8 11 11 8 12 1Z").asComposePath()
private val ROUND_HEART = pathOf("M3.5 5.6C3.1 5.6.6 3.8.6 2.1.6 1.2 1.3.6 2.1.6c.6 0 1.1.3 1.4.8.3-.5.8-.8 1.4-.8.8 0 1.5.6 1.5 1.5 0 1.7-2.5 3.5-2.9 3.5Z").asComposePath()

/** A four-pointed star, [side] wide. */
@Composable
internal fun rememberStar(side: Float, color: Color): Picture {
    val density = LocalDensity.current.density
    return remember(density, side, color) {
        picture(density, side, side) { scale(side / 24, side / 24, Offset.Zero) { drawPath(FOUR_POINTS, color) } }
    }
}

/** A heart, 14 × 12, its line darker. */
@Composable
internal fun rememberHeart(): Picture {
    val density = LocalDensity.current.density
    return remember(density) {
        picture(density, 14f, 12f) {
            scale(2f, 2f, Offset.Zero) {
                drawPath(ROUND_HEART, rgb(0xA02240), style = Stroke(0.8f, join = StrokeJoin.Round))
                drawPath(ROUND_HEART, rgb(0xFB7185))
            }
        }
    }
}

/** The three Zs of a sleeper, one larger than the other. */
@Composable
internal fun rememberZs(color: Color): List<Picture> {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    return remember(density, color) {
        val font = DrawnFont(Lettering.of(context))
        List(3) { i ->
            val size = 2f + i
            val z = font.line("Z", 0f, 0f, size).asComposePath()
            picture(density, font.width("Z") * size, DrawnFont.CAP * size) { drawPath(z, color) }
        }
    }
}

/** How bright a star is at [k] of its twinkle: down to 15 % and back, eased. */
internal fun twinkle(k: Double, ease: (Double) -> Double): Float = (1 - 0.85 * (if (k < 0.5) ease(k * 2) else 1 - ease(k * 2 - 1))).toFloat()

// ── What it says ────────────────────────────────────────────────────────────

private val BUBBLE_LINE = rgb(0x7C84AD)
private val BUBBLE_FOOT = rgb(0xE4E2F5)

/** The room between the bubble's outer edge and its words, its line included. */
internal const val BUBBLE_BORDER = 3f

/** The speech bubble behind the words, painted once for its size. */
internal fun Modifier.speechBubble(): Modifier = drawWithCache {
    val w = size.width / density
    val h = size.height / density
    val bubble = picture(density, w, h, pad = 24f) { bubble(w, h) }
    onDrawBehind { scale(density, density, Offset.Zero) { with(bubble) { at(0f, 0f) } } }
}

/** Its body, [w] by [h]: white, a grey line, shaded along its foot, its tail curving down to the mascot. */
private fun DrawScope.bubble(w: Float, h: Float) {
    val b = BUBBLE_BORDER
    fun box(left: Float, top: Float, right: Float, bottom: Float, r: Float) = Path().apply { addRoundRect(RoundRect(Rect(left, top, right, bottom), CornerRadius(r))) }
    val inner = box(b, b, w - b, h - b, 17f)
    drawPath(box(0f, 0f, w, h, 20f), BUBBLE_LINE)
    drawPath(inner, BUBBLE_FOOT)
    // The white, six higher, so the shade shows below it.
    drawPath(Path.combine(PathOperation.Intersect, inner, box(b, b - 6, w - b, h - b - 6, 17f)), Color.White)
    translate(23f, h - 2 * b) {
        val edge = Path().apply { moveTo(8f, 0f); cubicTo(8f, 8f, 6f, 13f, 1.5f, 18f); cubicTo(11f, 17f, 19f, 11f, 21f, 0f) }
        drawPath(edge, BUBBLE_FOOT)
        // Its line starts at the bubble's own, below the opening.
        val line = Path().apply { moveTo(7.7f, 4.5f); cubicTo(7f, 10f, 5f, 14.2f, 1.5f, 18f); cubicTo(9.8f, 17.3f, 17.6f, 12.6f, 20.2f, 4.5f) }
        drawPath(line, BUBBLE_LINE, style = Stroke(3f, join = StrokeJoin.Round))
    }
}

// ── The story's opening (iris.ts) ───────────────────────────────────────────

private const val OPEN_MS = 620

/** The story appears in a circle that opens from the middle, its rim in the page's accent. */
@Composable
internal fun CleanIris(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val p = rememberProgress(0.0, OPEN_MS / 1000.0, true)
    LaunchedEffect(Unit) {
        delay(OPEN_MS + 50L)
        onDone()
    }
    Canvas(modifier.fillMaxSize().ownLayer().semantics { hideFromAccessibility() }) {
        val k = p.value.toFloat()
        // Slow to start, then quickly past the edges.
        val r = (hypot(size.width, size.height) / 2 + 40.dp.toPx()) * k * k * (1.6f - 0.6f * k)
        val rim = min(26.dp.toPx(), r)
        aroundCircle(SolidColor(rgb(0x3D3488)), center, r + rim - 1)
        if (rim > 0f) drawCircle(rgb(0xFFD166), r + rim / 2, style = Stroke(rim))
    }
}
