package dev.plattnericus.pokyh.ui.recap

import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import dev.plattnericus.pokyh.ui.theme.ownLayer
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.plattnericus.pokyh.core.recap.RecapMotion
import dev.plattnericus.pokyh.core.recap.RecapPixelFont
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Mood
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Theme
import dev.plattnericus.pokyh.core.recap.RecapTerrain
import dev.plattnericus.pokyh.core.util.Ease
import dev.plattnericus.pokyh.ui.components.ArtSwitch
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.Mascot.Arms
import dev.plattnericus.pokyh.ui.pixel.Mascot.Eyes
import dev.plattnericus.pokyh.ui.pixel.Mascot.Mouth
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.MascotMotion
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.mascotLayers
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.PokyhFontFamily
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// The pieces the recap story is made of, as the website's components/recap draws them
// (RecapStory.tsx, recap.module.css, Backdrop.tsx): the pages' colors, the landscape behind them,
// the pixel type, the particles, the figures counting up, the marked sentences, a guess, the
// absence meter, a top five and the bar at a page's foot.

/** The website, as the story names it on pictures and in shared text. */
internal val RECAP_SITE: String get() = dev.plattnericus.pokyh.data.network.Config.Site.host

// ── The pages' colors (themes.ts) ───────────────────────────────────────────

internal class StoryColors(bg: Int, dot: Int, ground: Int, edge: Int, chip: Int, soft: Int, accent: Int, accentInk: Int) {
    val bgHex = bg
    val softHex = soft
    val chipHex = chip
    val accentHex = accent
    val bg = rgb(bg)
    val dot = rgb(dot)
    val ground = rgb(ground)
    val edge = rgb(edge)
    val chip = rgb(chip)
    val soft = rgb(soft)
    val accent = rgb(accent)
    val accentInk = rgb(accentInk)
}

internal fun rgb(hex: Int) = Color(0xFF000000.toInt() or hex)

private val THEMES = mapOf(
    Theme.Night to StoryColors(0x1B1640, 0x231D52, 0x2C2566, 0x3D3488, 0x2F2870, 0xD4CFFB, 0xFFD166, 0x1B1640),
    Theme.Brand to StoryColors(0x312A92, 0x3A32A6, 0x262079, 0x4F46E5, 0x3D35B0, 0xE0E7FF, 0x7EE8FA, 0x1E1B4B),
    Theme.Ocean to StoryColors(0x0B3B66, 0x0E4677, 0x0E5289, 0x1769AA, 0x0F4A7D, 0xD3E9FF, 0xFFD166, 0x0B3B66),
    Theme.Sky to StoryColors(0x1D4F91, 0x2259A1, 0x173F74, 0x3B82D6, 0x255EA8, 0xDBEAFE, 0xFDE68A, 0x16365F),
    Theme.Teal to StoryColors(0x0D4D4D, 0x105858, 0x116363, 0x178080, 0x125D5D, 0xCCFBF1, 0xFDE047, 0x0B3B3B),
    Theme.Mint to StoryColors(0x0F5132, 0x125C3A, 0x146C43, 0x1B8A56, 0x156240, 0xD1FAE5, 0xFEF08A, 0x0D3B25),
    Theme.Forest to StoryColors(0x1F3D1A, 0x25481F, 0x2D5A26, 0x3B7532, 0x2A5223, 0xDCFCE7, 0xFDBA74, 0x1F3D1A),
    Theme.Gold to StoryColors(0x6B4300, 0x7A4D00, 0x8A5800, 0xA86C00, 0x7D4F00, 0xFEF3C7, 0xFFE066, 0x3F2700),
    Theme.Sunset to StoryColors(0x7C2D12, 0x883214, 0x9A3412, 0xC2410C, 0x8F3313, 0xFFEDD5, 0xFDE047, 0x45180A),
    Theme.Candy to StoryColors(0x831843, 0x8F1B4A, 0x9D174D, 0xBE185D, 0x921A4B, 0xFCE7F3, 0xFDE68A, 0x4A0D26),
    Theme.Rose to StoryColors(0x881337, 0x94163D, 0x9F1239, 0xBE123C, 0x97163E, 0xFFE4E6, 0xFED7AA, 0x4C0A1F),
    Theme.Grape to StoryColors(0x4C1D95, 0x5521A6, 0x5B21B6, 0x6D28D9, 0x5622AB, 0xEDE9FE, 0xF9A8D4, 0x2E1065),
    Theme.Dusk to StoryColors(0x2A2770, 0x302C7E, 0x3730A3, 0x4338CA, 0x332F8C, 0xE0E7FF, 0xF0ABFC, 0x1E1B4B),
    Theme.Ember to StoryColors(0x8A3A0C, 0x97400E, 0xA54A0F, 0xC2570C, 0x9A440E, 0xFFEDD5, 0xFCD34D, 0x451A03),
    Theme.Alarm to StoryColors(0x7F1D1D, 0x8C2020, 0x991B1B, 0xB91C1C, 0x922020, 0xFEE2E2, 0xFDE047, 0x450A0A),
)

internal val Theme.colors: StoryColors get() = THEMES.getValue(this)

// ── Timing ──────────────────────────────────────────────────────────────────

/** Keyframes of one number: offsets 0…1, each segment with the easing of its start. */
internal class Track(private val frames: List<Triple<Double, Double, Ease>>) {
    operator fun invoke(t: Double): Double {
        val first = frames.first()
        if (t <= first.first) return first.second
        for (i in 1 until frames.size) {
            val b = frames[i]
            if (t <= b.first) {
                val a = frames[i - 1]
                val local = if (b.first > a.first) (t - a.first) / (b.first - a.first) else 1.0
                return a.second + (b.second - a.second) * a.third(local)
            }
        }
        return frames.last().second
    }
}

internal fun track(vararg frames: Triple<Double, Double, Ease>) = Track(frames.toList())
internal fun at(t: Double, v: Double, e: Ease = Ease.Linear) = Triple(t, v, e)

/**
 * The linear progress, 0 to 1, of a motion that starts [delay] seconds after it is first asked for
 * and runs [duration] seconds; 1 at once without [run] (a page left, reduced motion).
 */
@Composable
internal fun rememberProgress(delay: Double, duration: Double, run: Boolean): State<Double> {
    val p = remember { mutableDoubleStateOf(if (run) 0.0 else 1.0) }
    LaunchedEffect(run) {
        if (!run) {
            p.doubleValue = 1.0
            return@LaunchedEffect
        }
        var start = -1L
        while (p.doubleValue < 1.0) {
            withFrameNanosCompat { now ->
                if (start < 0) start = now
                p.doubleValue = (((now - start) / 1e9 - delay) / duration).coerceIn(0.0, 1.0)
            }
        }
    }
    return p
}

/** Seconds since it is first asked for, every frame while [running]. */
@Composable
internal fun rememberSeconds(running: Boolean = true): State<Double> {
    val s = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val from = s.doubleValue
        var start = -1L
        while (true) {
            withFrameNanosCompat { now ->
                if (start < 0) start = now
                s.doubleValue = from + (now - start) / 1e9
            }
        }
    }
    return s
}

private suspend inline fun withFrameNanosCompat(crossinline onFrame: (Long) -> Unit) {
    androidx.compose.runtime.withFrameNanos { onFrame(it) }
}

/** Sizes the story works out in dp, as text sizes that ignore the font scale (the page lays them out). */
@Composable
internal fun Float.dpText(): TextUnit = with(LocalDensity.current) { this@dpText.dp.toSp() }

internal fun Density.dpText(size: Float): TextUnit = size.dp.toSp()

// ── Pixel corners (recap.module.css .px) ────────────────────────────────────

/** Corners cut in two steps of [px], like a sprite's. */
internal class PixelCut(private val px: Dp = 4.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(pixelPath(size, with(density) { px.toPx() }))
}

internal fun pixelPath(size: Size, px: Float, left: Float = 0f, top: Float = 0f): Path {
    val p = min(px, min(size.width / 4, size.height / 4))
    val w = size.width
    val h = size.height
    val points = floatArrayOf(
        0f, 2 * p, p, 2 * p, p, p, 2 * p, p, 2 * p, 0f,
        w - 2 * p, 0f, w - 2 * p, p, w - p, p, w - p, 2 * p, w, 2 * p,
        w, h - 2 * p, w - p, h - 2 * p, w - p, h - p, w - 2 * p, h - p, w - 2 * p, h,
        2 * p, h, 2 * p, h - p, p, h - p, p, h - 2 * p, 0f, h - 2 * p,
    )
    return Path().apply {
        moveTo(left + points[0], top + points[1])
        var i = 2
        while (i < points.size) {
            lineTo(left + points[i], top + points[i + 1])
            i += 2
        }
        close()
    }
}

// ── Pixel type (PixelText.tsx, pixelFont.ts) ────────────────────────────────

/**
 * Text in the recap's pixel font, [size] dp per font pixel at most and as small as [min] to fit
 * [width]; whole steps only, so it stays crisp. Read out as the plain text. In the clean art style it
 * is set in round letters ([DrawnText]).
 */
@Composable
internal fun PixelText(text: String, size: Float, color: Color, modifier: Modifier = Modifier, min: Float = 2f, width: Dp? = null) {
    if (isClean()) {
        DrawnText(text, size, color, modifier, min, width)
        return
    }
    val w = RecapPixelFont.width(text).toFloat()
    var s = size
    if (width != null) while (s > min && w * s > width.value) s -= 1f
    val shape = remember(text, s) { RecapPixelFont.rects(text, s.toDouble()) }
    Canvas(
        modifier
            .requiredSize(shape.width.toFloat().dp, shape.height.toFloat().dp)
            .semantics { contentDescription = text },
    ) {
        for (r in shape.rects) {
            drawRect(color, Offset(r.x.toFloat().dp.toPx(), r.y.toFloat().dp.toPx()), Size(r.w.toFloat().dp.toPx(), r.h.toFloat().dp.toPx()))
        }
    }
}

// ── The landscape (Backdrop.tsx, terrain.worker.ts) ─────────────────────────

/**
 * One clock for every page's landscape, so the lines meet at the seams as they flow; and the bend
 * round the finger, kept in the story's own coordinates (the scroll added), so it stays under the
 * finger while the story moves. All in dp.
 *
 * The lines are worked out beside the app's own thread, one page after the other, as the website does
 * in a worker (terrain.worker.ts): neither the scroll nor anything on a page ever waits for them. A
 * phone too slow for sixty landscapes a second shows fewer of them, and all else as smooth as before.
 */
internal class TerrainClock {
    // From here to [moment] all belongs to the worker; what the page tells it is volatile.
    private val warp = RecapTerrain.Warp()
    /** How far the story is scrolled. */
    @Volatile var top = 0.0
    private var lx = 0.0
    private var ly = 0.0
    private var ls = 0.0
    @Volatile private var pointer: Offset? = null
    private var last = -1L
    private var t = 0.0

    /** The finger, in the story's visible box; null once it is lifted. */
    fun point(at: Offset?) { pointer = at }

    /** Page [index]'s lines at frame time [nanos], or without one as the landscape stands. */
    suspend fun lines(waves: List<RecapTerrain.Wave>, width: Double, height: Double, index: Int, nanos: Long?, room: RecapTerrain.Room): RecapTerrain.Lines =
        withContext(WORKER) { RecapTerrain.lines(waves, width, height, index, if (nanos == null) t else moment(nanos, width), warp, room) }

    /** The moment to draw at frame time [nanos]; time and the bend move on once per new frame, whichever page asks first. */
    private fun moment(nanos: Long, width: Double): Double {
        if (last < 0) {
            last = nanos
            return t
        }
        val dt = ((nanos - last) / 1e9).coerceIn(0.0, 0.05)
        if (dt == 0.0) return t
        last = nanos
        t += dt
        val p = pointer
        if (p != null) {
            val x = p.x.toDouble()
            val y = p.y + top
            if (ls < 0.01) {
                lx = x
                ly = y
            }
            val follow = 1 - exp(-dt / 0.05)
            lx += (x - lx) * follow
            ly += (y - ly) * follow
            ls += (1 - ls) * (1 - 0.02.pow(dt))
        } else {
            ls = 0.0
        }
        warp.resize(width)
        warp.step(if (ls > 0) RecapTerrain.Lens(lx, ly, ls) else null, dt)
        return t
    }

    private companion object {
        val WORKER = Dispatchers.Default.limitedParallelism(1)
    }
}

/**
 * A page's stretch of the story's landscape: contour lines a shade lighter than the page, every
 * fifth stronger. On the page in place it slowly flows and bends round the finger; while the story
 * is scrolled the pages beside it flow too, so the lines meet at the seam. Nothing is worked out for a
 * page that is not [seen].
 */
@Composable
internal fun TerrainBackdrop(waves: List<RecapTerrain.Wave>, index: Int, color: Color, clock: TerrainClock, flowing: Boolean, modifier: Modifier = Modifier, seen: () -> Boolean = { true }) {
    var room by remember { mutableStateOf(IntSize.Zero) }
    val drawn = remember { mutableStateOf<RecapTerrain.Lines?>(null) }
    // Two, in turn: one is drawn while the next lines are written into the other.
    val rooms = remember { arrayOf(RecapTerrain.Room(), RecapTerrain.Room()) }
    val density = LocalDensity.current.density
    val visible by rememberUpdatedState(seen)
    LaunchedEffect(flowing, room, waves, index) {
        if (room == IntSize.Zero) return@LaunchedEffect
        suspend fun next(nanos: Long?) {
            rooms.reverse()
            drawn.value = clock.lines(waves, room.width / density.toDouble(), room.height / density.toDouble(), index, nanos, rooms[0])
        }
        if (!flowing) next(null)
        while (flowing) {
            val nanos = androidx.compose.runtime.withFrameNanos { it }
            if (drawn.value == null || visible()) next(nanos)
        }
    }
    val plain = remember(color) { strokePaint(color.copy(alpha = color.alpha * 0.1f), 1f) }
    val strong = remember(color) { strokePaint(color.copy(alpha = color.alpha * 0.22f), 1.6f) }
    Canvas(modifier.fillMaxSize().onSizeChanged { room = it }.ownLayer()) {
        val lines = drawn.value ?: return@Canvas
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.scale(density, density)
            n.drawLines(lines.plain, 0, lines.plainSize, plain)
            n.drawLines(lines.strong, 0, lines.strongSize, strong)
            n.restore()
        }
    }
}

internal fun strokePaint(color: Color, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = width
    strokeCap = Paint.Cap.ROUND
    this.color = android.graphics.Color.argb((color.alpha * 255).roundToInt(), (color.red * 255).roundToInt(), (color.green * 255).roundToInt(), (color.blue * 255).roundToInt())
}

/** Fine grain over the ground, still (the website's fractal noise at 3.5 %). */
@Composable
internal fun StoryGrain(modifier: Modifier = Modifier) {
    val paint = remember {
        val side = 180
        val r = RecapMotion.seeded("grain")
        val pixels = IntArray(side * side) {
            val a = ((r() * 1.4 - 0.2).coerceIn(0.0, 1.0) * 255).roundToInt()
            (a shl 24) or 0xFFFFFF
        }
        val bitmap = android.graphics.Bitmap.createBitmap(pixels, side, side, android.graphics.Bitmap.Config.ARGB_8888)
        Paint().apply {
            shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            alpha = (0.035 * 255).roundToInt()
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.scale(density, density)
            n.drawRect(0f, 0f, size.width / density, size.height / density, paint)
            n.restore()
        }
    }
}

internal enum class FingerPhase { Down, Move, Up }

/** Follows the finger over the story without taking a touch from anything: for the lens, and to notice a swipe up past an open guess. */
internal fun Modifier.followFinger(onTouch: (FingerPhase, Offset) -> Unit): Modifier = composed {
    // The handler changes with the page; the pointer loop stays and always calls the latest one.
    val handler by rememberUpdatedState(onTouch)
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                when {
                    change.pressed && !change.previousPressed -> handler(FingerPhase.Down, change.position)
                    change.pressed -> handler(FingerPhase.Move, change.position)
                    change.previousPressed -> handler(FingerPhase.Up, change.position)
                }
            }
        }
    }
}

// ── How the mascot takes a figure (reactions.ts) ────────────────────────────

internal enum class FieldKind { Confetti, Stars, Rain, Alarm }
internal enum class LocalKind { Sparkle, Zzz, Hearts }

/** What flies over the page for each mood. */
internal val Mood.field: FieldKind?
    get() = when (this) {
        Mood.Wave, Mood.Great, Mood.Angel, Mood.Night -> FieldKind.Stars
        Mood.Legend, Mood.Party, Mood.Cheer -> FieldKind.Confetti
        Mood.Worried -> FieldKind.Rain
        Mood.Alarm -> FieldKind.Alarm
        else -> null
    }

/** What flies round the mascot for each mood. */
internal val Mood.local: LocalKind?
    get() = when (this) {
        Mood.Legend, Mood.Great, Mood.Good, Mood.Proud, Mood.Cool, Mood.Angel, Mood.Zap, Mood.Early -> LocalKind.Sparkle
        Mood.Sleepy, Mood.Night -> LocalKind.Zzz
        Mood.Love -> LocalKind.Hearts
        else -> null
    }

private fun pose(eyes: Eyes, look: Pair<Int, Int>, mouth: Mouth, arms: Arms) = Mascot.Pose(eyes, look, mouth, arms)
private val O = 0 to 0

/** The mascot's face and motion for each mood (reactions.ts). */
internal fun lookOf(mood: Mood): MascotLook = when (mood) {
    Mood.Wave -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Wave), wave = true, motion = MascotMotion.Hop)
    Mood.Legend -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Cheer), motion = MascotMotion.Jump)
    Mood.Great -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Cheer), motion = MascotMotion.Jump)
    Mood.Good -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Thumb), motion = MascotMotion.Hop)
    Mood.Ok -> MascotLook(pose(Eyes.Open, 1 to 0, Mouth.Smile, Arms.Wave), wave = true, blink = true)
    Mood.Meh -> MascotLook(pose(Eyes.Open, -1 to 0, Mouth.Wobble, Arms.Down), sweat = true, blink = true)
    Mood.Worried -> MascotLook(pose(Eyes.Wide, O, Mouth.O, Arms.Peek), mark = '!', sweat = true, motion = MascotMotion.Shake)
    Mood.Alarm -> MascotLook(pose(Eyes.Closed, O, Mouth.Frown, Arms.Cover), mark = '!', sweat = true, motion = MascotMotion.Shake)
    Mood.Proud -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Thumb), motion = MascotMotion.Hop)
    Mood.Love -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Wave), wave = true, motion = MascotMotion.Hop)
    Mood.Focused -> MascotLook(pose(Eyes.Open, 1 to 0, Mouth.Flat, Arms.Lens), blink = true)
    Mood.Sleepy -> MascotLook(pose(Eyes.Closed, O, Mouth.O, Arms.Down), think = true)
    Mood.Party -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Cheer), motion = MascotMotion.Jump)
    Mood.Cool -> MascotLook(pose(Eyes.Open, 1 to 0, Mouth.Smile, Arms.Thumb), motion = MascotMotion.Hop)
    Mood.Curious -> MascotLook(pose(Eyes.Open, 1 to -1, Mouth.O, Arms.Lens), mark = '?')
    Mood.Peek -> MascotLook(pose(Eyes.Open, 1 to 1, Mouth.O, Arms.Peek), blink = true)
    Mood.Angry -> MascotLook(pose(Eyes.Angry, O, Mouth.Frown, Arms.Fists), anger = true, motion = MascotMotion.Fume)
    Mood.Angel -> MascotLook(pose(Eyes.Closed, O, Mouth.Smile, Arms.Down), motion = MascotMotion.Hop)
    Mood.Zap -> MascotLook(pose(Eyes.Wide, O, Mouth.Grin, Arms.Cheer), motion = MascotMotion.Buzz)
    Mood.Night -> MascotLook(pose(Eyes.Closed, O, Mouth.Smile, Arms.Down))
    Mood.Early -> MascotLook(pose(Eyes.Wide, O, Mouth.Grin, Arms.Wave), wave = true, motion = MascotMotion.Jump)
    Mood.Cheer -> MascotLook(pose(Eyes.Happy, O, Mouth.Grin, Arms.Cheer), motion = MascotMotion.Hop)
}

// ── Particles (reactions.ts, recap.module.css) ──────────────────────────────

private val CONFETTI = intArrayOf(0xFDE047, 0xF472B6, 0x60A5FA, 0x34D399, 0xFB923C, 0xC4B5FD, 0xF87171).map { rgb(it) }

/** Confetti, stars, rain, or hazard stripes round the page; seeded per page, so they stay where they are. */
@Composable
internal fun FieldParticles(kind: FieldKind, seed: String, colors: StoryColors, modifier: Modifier = Modifier) {
    val pieces = remember(kind, seed) {
        val r = RecapMotion.seeded(seed + kind.name.lowercase())
        val n = when (kind) {
            FieldKind.Confetti -> 28
            FieldKind.Stars -> 14
            FieldKind.Rain -> 30
            FieldKind.Alarm -> 0
        }
        List(n) { DoubleArray(6) { r() } }
    }
    val seconds = rememberSeconds()
    val clean = isClean()
    val star = rememberStar(12f, colors.soft)
    Canvas(modifier.fillMaxSize()) {
        val time = seconds.value
        val w = size.width / density
        val h = size.height / density
        scale(density, density, pivot = Offset.Zero) {
            when (kind) {
                FieldKind.Confetti -> pieces.forEachIndexed { i, p ->
                    val side = (6 + (p[2] * 2).roundToInt() * 2).toFloat()
                    val d = 2.8 + p[3] * 2.4
                    val k = ((time + p[4] * 5) / d) % 1.0
                    val dx = ((p[5] - 0.5) * 12).roundToInt() * 10 * k
                    val y = -12 + (h * 1.05 + 12) * k
                    val turn = ((p[2] - 0.5) * 8).roundToInt() * 90 * k
                    val cx = (p[0] * w + dx + side / 2).toFloat()
                    val cy = (y + side / 2).toFloat()
                    rotate(turn.toFloat(), pivot = Offset(cx, cy)) {
                        val round = if (clean) side * 0.32f else 0f
                        drawRoundRect(CONFETTI[i % CONFETTI.size], Offset(cx - side / 2, cy - side / 2), Size(side, side), CornerRadius(round))
                    }
                }
                FieldKind.Stars -> pieces.forEach { p ->
                    val d = 1.4 + p[3] * 2
                    val k = ((time + p[4] * 3) / d) % 1.0
                    val x = ((0.04 + p[0] * 0.92) * w).toFloat()
                    val y = ((0.08 + p[1] * 0.58) * h).toFloat()
                    if (clean) with(star) { at(x, y, twinkle(k, Ease.EaseInOut::invoke)) }
                    else plus(this, x, y, 3f, colors.soft.copy(alpha = if (k < 0.5) 1f else 0.15f))
                }
                FieldKind.Rain -> pieces.forEach { p ->
                    val d = 0.7 + p[3] * 0.5
                    val k = ((time + p[4] * 2) / d) % 1.0
                    val y = -16 + (h * 1.05 + 16) * k
                    drawRoundRect(colors.soft, Offset((p[0] * 1.04 * w - 12 * k).toFloat(), y.toFloat()), Size(3f, 9f), CornerRadius(if (clean) 1.5f else 0f))
                }
                // Blinking, or (drawn) breathing: down to a quarter and back.
                FieldKind.Alarm -> if (clean) {
                    val k = (time / 1.8) % 1.0
                    val dim = if (k < 0.5) Ease.EaseInOut(k * 2) else 1 - Ease.EaseInOut(k * 2 - 1)
                    hazard(this, w, h, (1 - 0.75 * dim).toFloat())
                } else if ((time / 0.9) % 1.0 < 0.5) hazard(this, w, h)
            }
        }
    }
}

/** A plus of five squares of [u], its centre square at [x], [y]. */
private fun plus(d: DrawScope, x: Float, y: Float, u: Float, color: Color) {
    val s = Size(u, u)
    d.drawRect(color, Offset(x, y), s)
    d.drawRect(color, Offset(x + u, y), s)
    d.drawRect(color, Offset(x - u, y), s)
    d.drawRect(color, Offset(x, y + u), s)
    d.drawRect(color, Offset(x, y - u), s)
}

/** Yellow and black stripes, 8 wide, round the page. */
private fun hazard(d: DrawScope, w: Float, h: Float, alpha: Float = 1f) {
    val band = 8f
    val frame = Path().apply {
        addRect(Rect(0f, 0f, w, band))
        addRect(Rect(0f, h - band, w, h))
        addRect(Rect(0f, 0f, band, h))
        addRect(Rect(w - band, 0f, w, h))
    }
    val black = Path()
    fun tile(x: Float, y: Float) {
        black.moveTo(x, y); black.lineTo(x + 8, y); black.lineTo(x, y + 8); black.close()
        black.moveTo(x + 16, y); black.lineTo(x + 16, y + 8); black.lineTo(x + 8, y + 16); black.lineTo(x, y + 16); black.close()
    }
    var x = 0f
    while (x < w) { tile(x, 0f); tile(x, h - band); x += 16 }
    var y = 0f
    while (y < h) { tile(0f, y); tile(w - band, y); y += 16 }
    d.clipPath(frame) {
        drawRect(rgb(0xFACC15), alpha = alpha)
        drawPath(black, rgb(0x111111), alpha = alpha)
    }
}

private val HEART = listOf(".##.##.", "#######", "#######", ".#####.", "..###..", "...#...")

/** Sparkles, z's or hearts round the mascot. */
@Composable
internal fun LocalParticles(kind: LocalKind, seed: String, colors: StoryColors, modifier: Modifier = Modifier) {
    val r = remember(kind, seed) {
        val next = RecapMotion.seeded(seed + kind.name.lowercase())
        List(6) { doubleArrayOf(next(), next(), next()) }
    }
    val zs = remember { List(3) { RecapPixelFont.rects("Z", (2 + it).toDouble()) } }
    val clean = isClean()
    val star = rememberStar(18f, colors.accent)
    val drawnZs = rememberZs(colors.soft)
    val heart = rememberHeart()
    val seconds = rememberSeconds()
    Canvas(modifier) {
        val time = seconds.value
        val w = size.width / density
        val h = size.height / density
        scale(density, density, pivot = Offset.Zero) {
            when (kind) {
                LocalKind.Sparkle -> r.forEach { (x, y, d) ->
                    val period = 1 + d * 1.2
                    val k = ((time + d * 2) / period) % 1.0
                    val px = ((0.08 + x * 0.84) * w).toFloat()
                    val py = ((0.06 + y * 0.58) * h).toFloat()
                    if (clean) with(star) { at(px, py, twinkle(k, Ease.EaseInOut::invoke)) }
                    else plus(this, px, py, 4f, colors.accent.copy(alpha = if (k < 0.5) 1f else 0.15f))
                }
                LocalKind.Zzz -> for (i in 0 until 3) {
                    if (time < i) continue
                    val (t, opacity) = rise(((time - i) / 3) % 1.0)
                    translate((w * 0.6 + t * (16 + i * 8)).toFloat(), (h * 0.22 - t * 90).toFloat()) {
                        if (clean) with(drawnZs[i]) { at(0f, 0f, opacity.toFloat()) }
                        else for (rect in zs[i].rects) {
                            drawRect(colors.soft.copy(alpha = opacity.toFloat()), Offset(rect.x.toFloat(), rect.y.toFloat()), Size(rect.w.toFloat(), rect.h.toFloat()))
                        }
                    }
                }
                LocalKind.Hearts -> r.take(4).forEachIndexed { i, (x, _, d) ->
                    val period = 2.2 + d
                    if (time < i * 0.7) return@forEachIndexed
                    val (t, opacity) = rise(((time - i * 0.7) / period) % 1.0)
                    val unit = 2f
                    translate((((0.28 + x * 0.44) * w) + t * ((x - 0.5) * 5).roundToInt() * 10).toFloat(), (h * 0.66 - 12 - t * 90).toFloat()) {
                        if (clean) with(heart) { at(0f, 0f, opacity.toFloat()) }
                        else HEART.forEachIndexed { row, bits ->
                            bits.forEachIndexed { col, bit ->
                                if (bit == '#') drawRect(rgb(0xFB7185).copy(alpha = opacity.toFloat()), Offset(col * unit, row * unit), Size(unit, unit))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val RISE_EASE = Ease(0.0, 0.0, 0.58, 1.0)

/** rc-rise: up and out, in at 15 %, gone at the end; eased out within each stretch, as CSS does. */
private fun rise(k: Double): Pair<Double, Double> {
    val opacity = if (k < 0.15) RISE_EASE(k / 0.15) else 1 - RISE_EASE((k - 0.15) / 0.85)
    return RISE_EASE(k) to opacity
}

// ── The mascot at the foot, and what it says ────────────────────────────────

/**
 * The mascot, dropping in, with what it says beside its head. Its box is the website's sprite box:
 * 52 wide for the sprite's 40, 18 rows above its head for hats and signs.
 */
@Composable
internal fun StoryBuddy(mood: Mood, id: String, colors: StoryColors, width: Dp, screenW: Dp, screenH: Dp, run: Boolean, say: String? = null) {
    val reduced = rememberReducedMotion()
    val height = width * 55f / 52f
    val p by rememberProgress(0.1, 0.6, run && !reduced)
    Box(Modifier.size(width, height)) {
        Box(
            Modifier
                .size(width, height)
                .graphicsLayer {
                    translationY = -48.dp.toPx() * (1 - Ease.Spring(p)).toFloat()
                    alpha = min(1.0, p * 3).toFloat()
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val local = mood.local
            if (local != null && !reduced) {
                // 30 % above the mascot's box and 16 % to each side.
                LocalParticles(local, id, colors, Modifier.align(Alignment.BottomCenter).wrapContentSize(Alignment.BottomCenter, unbounded = true).size(width * 1.32f, height * 1.3f))
            }
            ArtSwitch(
                Modifier.width(width),
                pixel = {
                    PixelArt(
                        scene = PixelScene(Mascot.W + 12, Mascot.H + 18, mascotLayers(lookOf(mood), "buddy:$id:$mood", marksBeside = true), x0 = -6, y0 = -18),
                        modifier = Modifier.width(width),
                        clip = false,
                    )
                },
                clean = { CleanBuddy(mood, "buddy:$id", Modifier.width(width)) },
            )
        }
        if (say != null) {
            androidx.compose.runtime.key(say) {
                SpeechBubble(
                    say, maxWidth = min(240f, screenW.value * 0.4f).dp, size = min(22f, max(15f, screenH.value * 0.021f)),
                    modifier = Modifier.align(Alignment.BottomStart).layout { measurable, _ ->
                        val bubble = measurable.measure(Constraints())
                        // At the mascot's shoulder, or as far in as the screen's edge asks for: the
                        // further in, the higher, so it never covers the eyes.
                        val shoulder = (width * 0.86f).roundToPx()
                        val x = minOf(shoulder, ((screenW + width) / 2 - 12.dp).roundToPx() - bubble.width)
                        val up = (height * 0.58f).toPx() + (shoulder - x) * 1.3f
                        layout(0, 0) { bubble.place(x, -up.roundToInt() - bubble.height) }
                    },
                )
            }
        }
    }
}

@Composable
internal fun SpeechBubble(text: String, maxWidth: Dp, size: Float, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val clean = isClean()
    val p by rememberProgress(0.0, 0.45, !reduced)
    Text(
        text,
        style = TextStyle(fontFamily = PokyhFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = size.dpText(), lineHeight = (size * 1.2f).dpText()),
        color = rgb(0x14121F),
        modifier = modifier
            .wrapContentSize(unbounded = true, align = Alignment.BottomStart)
            .widthIn(max = maxWidth)
            .graphicsLayer {
                val e = Ease.Pop(p).toFloat()
                transformOrigin = TransformOrigin(0f, 1f)
                scaleX = 0.6f + 0.4f * e
                scaleY = 0.6f + 0.4f * e
                translationX = -10.dp.toPx() * (1 - e)
                translationY = 8.dp.toPx() * (1 - e)
                alpha = min(1.0, p * 2).toFloat()
            }
            .then(if (clean) Modifier.speechBubble().padding(BUBBLE_BORDER.dp) else Modifier.background(Color.White, PixelCut(4.dp)))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

// ── Type ────────────────────────────────────────────────────────────────────

/**
 * How large display type gets: as large as the column allows for [fit]'s characters, on at most
 * [lines] lines, never above [cap] (RecapStory.tsx Display).
 */
internal fun displaySize(fit: String, column: Float, cap: Float, lines: Int = 1): Float {
    val longest = fit.split(Regex("\\s+")).maxOfOrNull { it.length } ?: 0
    val n = max(3, if (lines == 1) fit.length else max(longest, ceil(fit.length.toDouble() / lines).toInt()))
    return min(column / (n * 0.6f), cap)
}

internal fun heavy(size: Float, density: Density, tracking: Float = 0f, weight: FontWeight = FontWeight.ExtraBold, line: Float = 1.0f) = TextStyle(
    fontFamily = PokyhFontFamily,
    fontWeight = weight,
    fontSize = density.dpText(size),
    lineHeight = density.dpText(size * line),
    letterSpacing = tracking.em,
)

/**
 * Large type as the website sets it: heavy, tight, centred, on at most [lines] lines; shrunk (to
 * 40 % at most) when a word would not fit, never broken inside a word. [fit]: what has to fit, where
 * the text changes with every picture and must keep its size.
 */
@Composable
internal fun DisplayText(text: String, size: Float, color: Color, modifier: Modifier = Modifier, lines: Int = 1, align: TextAlign = TextAlign.Center, fit: String = text) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val fitted = remember(fit, size, room, lines) { fitSize(measurer, fit, size, room, lines, density) }
        Text(
            text,
            style = heavy(fitted, density, tracking = -0.055f, line = 1.0f).copy(textAlign = align, fontFeatureSettings = "tnum"),
            color = color,
            maxLines = lines,
            softWrap = lines > 1,
        )
    }
}

private fun fitSize(measurer: TextMeasurer, text: String, size: Float, room: Int, lines: Int, density: Density): Float {
    if (room == Constraints.Infinity) return size
    var s = size
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    while (s > size * 0.4f) {
        val style = heavy(s, density, tracking = -0.055f, line = 1.0f)
        val widest = words.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0
        val all = measurer.measure(text, style, constraints = Constraints(maxWidth = room), maxLines = lines + 1)
        if (widest <= room && all.lineCount <= lines) return s
        s *= 0.95f
    }
    return s
}

/** How a page's figure or name comes in (data-enter): rising out of a line, zooming in out of focus, unfolding, swinging in. */
@Composable
internal fun Modifier.heroEnter(enter: RecapMotion.Enter, run: Boolean, delay: Double = 0.1): Modifier {
    val reduced = rememberReducedMotion()
    val p = rememberProgress(delay, 1.1, run && !reduced)
    return this
        .graphicsLayer {
            val t = p.value
            val e = Ease.Out(t).toFloat()
            when (enter) {
                RecapMotion.Enter.Rise -> {
                    scaleX = 0.92f + 0.08f * e
                    scaleY = 0.92f + 0.08f * e
                    translationY = 0.4f * size.height * (1 - e)
                    alpha = Ease.Out(min(1.0, t / 0.3)).toFloat()
                }
                RecapMotion.Enter.Zoom -> {
                    scaleX = 2.1f - 1.1f * e
                    scaleY = 2.1f - 1.1f * e
                    blur(16.dp.toPx() * (1 - e))
                    alpha = Ease.Out(min(1.0, t / 0.4)).toFloat()
                }
                RecapMotion.Enter.Flip -> {
                    translationY = 0.24f * size.height * (1 - e)
                    rotationX = -85f * (1 - e)
                    cameraDistance = max(this.size.width, this.size.height) / 0.6f
                    alpha = Ease.Out(min(1.0, t / 0.35)).toFloat()
                }
                RecapMotion.Enter.Swing -> {
                    translationX = -0.18f * size.width * (1 - e)
                    rotationZ = -9f * (1 - e)
                    blur(6.dp.toPx() * (1 - e))
                    alpha = Ease.Out(min(1.0, t / 0.4)).toFloat()
                }
            }
        }
        .drawWithContent {
            // Out of a line: uncovered from the bottom up (clip-path inset 100% → -20%).
            val t = p.value
            if (enter != RecapMotion.Enter.Rise || t >= 1) {
                drawContent()
            } else {
                val top = size.height * (1 - 1.2f * Ease.Out(t).toFloat())
                clipRect(-size.width * 0.2f, top, size.width * 1.2f, size.height * 1.2f) { this@drawWithContent.drawContent() }
            }
        }
}

/** Out of focus is the dearest thing a phone can draw: only where it has that to spare ([RecapStory] asks once). */
internal var storyBlurs = true

private fun androidx.compose.ui.graphics.GraphicsLayerScope.blur(radius: Float) {
    renderEffect = if (storyBlurs && radius > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(radius, radius, TileMode.Decal) else null
}

/** rc-in: up 18 dp and in, the [i]th of a page's parts a little later. */
@Composable
internal fun Modifier.storyIn(i: Double, run: Boolean, duration: Double = 0.55, base: Double = 0.12, step: Double = 0.07, ease: Ease = Ease.In): Modifier {
    val reduced = rememberReducedMotion()
    val p = rememberProgress(i * step + base, duration, run && !reduced)
    return graphicsLayer {
        val e = ease(p.value).toFloat()
        translationY = 18.dp.toPx() * (1 - e)
        alpha = e
    }
}

/** A count: on the page in place it counts up to its figure, eased, a moment after it comes. */
@Composable
internal fun CountUp(target: Double, from: Double, size: Float, color: Color, run: Boolean, modifier: Modifier = Modifier, render: (Double) -> String) {
    val span = abs(target - from)
    val duration = if (span < 5) 0.7 else if (span < 50) 1.1 else 1.7
    val t by rememberProgress(0.35, duration, run)
    val eased = if (t >= 1) 1.0 else 1 - 2.0.pow(-10 * t)
    val final = render(target)
    val widest = remember(final) { render(from).let { if (it.length > final.length) it else final } }
    DisplayText(render(from + (target - from) * eased), size, color, modifier.clearAndSetSemantics { contentDescription = final }, fit = widest)
}

/** A sentence word by word, the part in *stars* marked as with a highlighter; a stop right after it stays with it. */
internal object MarkedWords {
    data class Piece(val text: String, val mark: Boolean)

    fun words(text: String): List<List<Piece>> {
        val words = ArrayList<MutableList<Piece>>()
        text.split("*").forEachIndexed { i, part ->
            if (part.isEmpty()) return@forEachIndexed
            if (i % 2 == 1) {
                words.add(mutableListOf(Piece(part.trim(), true)))
                return@forEachIndexed
            }
            val glued = !part.first().isWhitespace() && words.isNotEmpty()
            part.split(" ").forEachIndexed { j, w ->
                if (w.isEmpty()) return@forEachIndexed
                if (j == 0 && glued) words.last().add(Piece(w, false)) else words.add(mutableListOf(Piece(w, false)))
            }
        }
        return words
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun MarkedText(text: String, size: Float, colors: StoryColors, enter: RecapMotion.Enter, run: Boolean, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val animate = run && !reduced
    val words = remember(text) { MarkedWords.words(text) }
    val density = LocalDensity.current
    val style = heavy(size, density, tracking = -0.04f, line = 1.18f)
    FlowRow(
        modifier.clearAndSetSemantics { contentDescription = text.replace("*", "") },
        horizontalArrangement = Arrangement.spacedBy((size * 0.26f).dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy((size * 0.08f).dp),
    ) {
        words.forEachIndexed { w, pieces ->
            val p = rememberProgress(w * 0.07 + 0.15, 0.8, animate)
            Row(Modifier.wordEnter(enter, p, size)) {
                pieces.forEach { piece ->
                    if (piece.mark) MarkWord(piece.text, size, style, colors, w, animate)
                    else Text(piece.text, style = style, color = Color.White, softWrap = false)
                }
            }
        }
    }
}

/** The arrow at the foot of a page: now and then it bounces. */
private val BOUNCE = track(at(0.0, 0.0, Ease.EaseInOut), at(0.7, 0.0, Ease.EaseInOut), at(0.8, 5.0, Ease.EaseInOut), at(0.9, -2.0, Ease.EaseInOut), at(1.0, 0.0))

/** A marked word: the highlighter drawn across it (in six strokes; in one go in the clean art style), then its ink. */
@Composable
private fun MarkWord(text: String, size: Float, style: TextStyle, colors: StoryColors, index: Int, run: Boolean) {
    val t = rememberProgress(index * 0.08 + 0.6, 0.45, run)
    val clean = isClean()
    val marked by remember { derivedStateOf { t.value >= 1 } }
    Text(
        text,
        style = style,
        color = if (marked) colors.accentInk else Color.White,
        softWrap = false,
        modifier = Modifier
            .drawBehind {
                val u = size.dp.toPx()
                val stroke = if (clean) MARKER(t.value) else ceil(t.value * 6) / 6
                drawRoundRect(
                    colors.accent, Offset(-u * 0.02f, u * 0.1f), Size(((this.size.width + u * 0.04f) * stroke).toFloat(), this.size.height - u * 0.12f),
                    CornerRadius(if (clean) u * 0.2f else 0f),
                )
            }
            .padding(horizontal = (size * 0.14f).dp),
    )
}

private val MARKER = Ease(0.3, 0.0, 0.2, 1.0)

/** A word's way in, as the page's figure comes in. */
private fun Modifier.wordEnter(enter: RecapMotion.Enter, p: State<Double>, size: Float): Modifier = graphicsLayer {
    val e = Ease.Out(p.value).toFloat()
    val u = size.dp.toPx()
    when (enter) {
        RecapMotion.Enter.Rise -> {
            translationY = 0.7f * u * (1 - e)
            blur(6.dp.toPx() * (1 - e))
            alpha = e
        }
        RecapMotion.Enter.Zoom -> {
            scaleX = 1.9f - 0.9f * e
            scaleY = 1.9f - 0.9f * e
            blur(10.dp.toPx() * (1 - e))
            alpha = e
        }
        RecapMotion.Enter.Flip -> {
            rotationX = -90f * (1 - e)
            cameraDistance = max(this.size.width, this.size.height) / 0.5f
            alpha = e
        }
        RecapMotion.Enter.Swing -> {
            translationY = -0.9f * u * (1 - e)
            rotationZ = -7f * (1 - e)
            alpha = e
        }
    }
}

// ── The absence rate (Meter) ────────────────────────────────────────────────

/** The absence rate on a scale from 0 to 100 %: filled up to it, the limit marked. */
@Composable
internal fun StoryMeter(value: Double, limit: Double, you: String, limitLabel: String, colors: StoryColors, fontSize: Float, run: Boolean, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val at = value.coerceIn(0.0, 100.0)
    val over = value >= limit
    val p = rememberProgress(0.9, 1.2, run && !reduced)
    val density = LocalDensity.current
    val font = heavy(fontSize, density, weight = FontWeight.Bold, line = 1.2f).copy(fontFeatureSettings = "tnum")
    Layout(
        content = {
            Canvas(Modifier) {
                val w = size.width
                val trackTop = 30.dp.toPx()
                val th = 12.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.16f), Offset(0f, trackTop), Size(w, th), androidx.compose.ui.geometry.CornerRadius(th / 2))
                val fill = max(w * (at / 100).toFloat(), 12.dp.toPx()) * Ease.Out(p.value).toFloat()
                if (fill > 0) drawRoundRect(if (over) rgb(0xF87171) else colors.accent, Offset(0f, trackTop), Size(fill, th), androidx.compose.ui.geometry.CornerRadius(th / 2))
                val mark = w * (limit / 100).toFloat()
                drawRoundRect(Color.White, Offset(mark - 1.5.dp.toPx(), trackTop + th / 2 - 13.dp.toPx()), Size(3.dp.toPx(), 26.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            }
            Text(you, style = font, color = if (over) rgb(0xFCA5A5) else colors.accent, softWrap = false)
            Text(limitLabel, style = font, color = Color.White, softWrap = false)
            Text("0 %", style = font, color = colors.soft.copy(alpha = 0.8f), softWrap = false)
            Text("100 %", style = font, color = colors.soft.copy(alpha = 0.8f), softWrap = false)
        },
        modifier = modifier.height(68.dp).clearAndSetSemantics { contentDescription = "$you, $limitLabel" },
    ) { m, c ->
        val w = c.maxWidth
        val h = 68.dp.roundToPx()
        val loose = Constraints()
        val bar = m[0].measure(Constraints.fixed(w, h))
        val youP = m[1].measure(loose)
        val limitP = m[2].measure(loose)
        val zero = m[3].measure(loose)
        val hundred = m[4].measure(loose)
        layout(w, h) {
            bar.place(0, 0)
            val youX = when {
                at < 8 -> 0
                at > 92 -> w - youP.width
                else -> (w * at / 100 - youP.width / 2.0).roundToInt()
            }
            youP.place(youX, 0)
            limitP.place((w * limit / 100 - limitP.width / 2.0).roundToInt(), h - limitP.height)
            zero.place(0, h - zero.height)
            hundred.place(w - hundred.width, h - hundred.height)
        }
    }
}

// ── A top five (TopList) ────────────────────────────────────────────────────

@Composable
internal fun TopList(rows: List<RecapStoryModel.ListRow>, colors: StoryColors, screenW: Float, screenH: Float, enter: RecapMotion.Enter, run: Boolean, label: (RecapStoryModel.ListRow) -> String) {
    val width = min(620f, screenW - 48)
    val h = screenH
    val density = LocalDensity.current
    val rowFont = min(28f, max(17f, h * 0.024f))
    val valueFont = min(22f, max(14f, h * 0.02f))
    val valueStyle = heavy(valueFont, density, weight = FontWeight.Bold, line = 1.2f).copy(fontFeatureSettings = "tnum")
    val five = rows.take(5)
    Column(Modifier.width(width.dp).padding(top = min(40f, max(16f, h * 0.03f)).dp)) {
        five.firstOrNull()?.let { first ->
            val name = label(first)
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { drawRect(Color.White.copy(alpha = 0.22f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
                    .padding(bottom = min(24f, max(12f, h * 0.02f)).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                PixelText("#1", 6f, colors.accent, min = 3f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisplayText(
                        name, displaySize(name, width * 0.78f, h * 0.12f, lines = 2), colors.accent, lines = 2, align = TextAlign.Start,
                        modifier = Modifier.heroEnter(enter, run, delay = 0.2),
                    )
                    Text(first.display, style = valueStyle, color = colors.soft)
                }
            }
        }
        five.drop(1).forEachIndexed { i, row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .storyIn(i.toDouble(), run, duration = 0.7, base = 0.7, step = 0.09, ease = Ease.Out)
                    .drawBehind { drawRect(Color.White.copy(alpha = 0.12f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
                    .padding(vertical = min(16f, max(9f, h * 0.014f)).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.width((rowFont * 3.4f).dp)) { PixelText("#${row.rank ?: (i + 2)}", 3f, colors.accent, min = 2f) }
                Text(label(row), style = heavy(rowFont, density, weight = FontWeight.Bold, line = 1.2f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(row.display, style = valueStyle, color = colors.soft, maxLines = 1)
            }
        }
    }
}

// ── A guess ─────────────────────────────────────────────────────────────────

internal enum class AnswerState { Right, Wrong, Off }

@Composable
internal fun GuessAnswers(options: List<String>, answer: Int, picked: Int?, nudge: Int, colors: StoryColors, screenW: Float, screenH: Float, run: Boolean, onPick: (Int) -> Unit) {
    val reduced = rememberReducedMotion()
    val h = screenH
    val font = min(24f, max(17f, h * 0.024f))
    val shake = remember { Animatable(0f) }
    // Trying to go on before answering: the answers shake once.
    LaunchedEffect(nudge) {
        if (nudge == 0 || reduced) return@LaunchedEffect
        for (x in floatArrayOf(-7f, 7f, -7f, 7f, 0f)) shake.animateTo(x, tween(84))
    }
    Column(
        Modifier
            .widthIn(max = min(440f, screenW - 48).dp)
            .fillMaxWidth()
            .padding(top = min(56f, max(22f, h * 0.044f)).dp)
            .graphicsLayer { translationX = shake.value.dp.toPx() },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        options.forEachIndexed { i, option ->
            val state = when {
                picked == null -> null
                i == answer -> AnswerState.Right
                i == picked -> AnswerState.Wrong
                else -> AnswerState.Off
            }
            AnswerButton(
                option, state, colors, font, min(72f, max(54f, h * 0.07f)),
                modifier = Modifier
                    .testTag("recapAnswer$i")
                    .storyIn(i.toDouble(), run, duration = 0.5, base = 0.9, step = 0.09),
            ) { if (picked == null) onPick(i) }
        }
    }
}

/** One answer: lit green with a check when it's the right one, red and shaking when it was the wrong pick, faded otherwise. */
@Composable
private fun AnswerButton(text: String, state: AnswerState?, colors: StoryColors, font: Float, height: Float, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fill by animateColorAsState(
        when (state) {
            AnswerState.Right -> rgb(0x4ADE80)
            AnswerState.Wrong -> rgb(0xF87171)
            else -> colors.chip
        },
        tween(300), label = "answerFill",
    )
    val ink by animateColorAsState(
        when (state) {
            AnswerState.Right -> rgb(0x052E1F)
            AnswerState.Wrong -> rgb(0x450A0A)
            else -> Color.White
        },
        tween(300), label = "answerInk",
    )
    val fade by animateFloatAsState(if (state == AnswerState.Off) 0.4f else 1f, tween(300), label = "answerFade")
    val shake = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    LaunchedEffect(state == AnswerState.Wrong) {
        if (state != AnswerState.Wrong) return@LaunchedEffect
        for (x in floatArrayOf(-8f, 8f, -8f, 8f, 0f)) shake.animateTo(x, tween(88))
    }
    LaunchedEffect(state == AnswerState.Right) {
        if (state != AnswerState.Right) return@LaunchedEffect
        swell.animateTo(0.06f, tween(200))
        swell.animateTo(0f, tween(300))
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.97f else 1f, tween(150), label = "answerPress")
    val density = LocalDensity.current
    val edged = state == null || state == AnswerState.Off
    val clean = isClean()
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = shake.value.dp.toPx()
                scaleX = (1 + swell.value) * press
                scaleY = (1 + swell.value) * press
                alpha = fade
            }
            .heightIn(min = height.dp)
            .drawBehind {
                val path = if (clean) Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(16.dp.toPx()))) } else pixelPath(size, 4.dp.toPx())
                drawPath(path, fill)
                if (edged) clipPath(path) { drawPath(path, colors.edge, style = Stroke(6.dp.toPx())) }
            }
            .clickable(interactionSource = source, indication = null, enabled = state == null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { if (state == AnswerState.Right) this.selected = true }
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, style = heavy(font, density, line = 1.2f), color = ink, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (state == AnswerState.Right) Icon(PokyhIcons.recapCheck, null, tint = ink, modifier = Modifier.size(22.dp))
        if (state == AnswerState.Wrong) Icon(PokyhIcons.recapClose, null, tint = ink, modifier = Modifier.size(22.dp))
    }
}

// ── The bar at a page's foot (Cue) ──────────────────────────────────────────

private val SPLIT_A = Ease(0.45, 0.0, 0.55, 1.0)
private val SPLIT_B = Ease(0.3, 0.0, 0.2, 1.0)
private val SPLIT_C = Ease(0.4, 0.0, 0.6, 1.0)
private val SPLIT_D = Ease(0.25, 0.75, 0.2, 1.0)

/**
 * It fills while the page is read, then turns into the arrow to the next one. Once it has run out,
 * its right half splits off as a white drop and unrolls into a pill that shares the page as a picture.
 */
@Composable
internal fun CueBar(durationMs: Double, colors: StoryColors, label: String, onNext: () -> Unit, shareLabel: String? = null, onShare: (() -> Unit)? = null) {
    val reduced = rememberReducedMotion()
    // It is laid out anew only while it changes its shape, for a second once the time is up. Before that
    // it fills and after it the arrow bounces: both are only drawn.
    val clock = rememberSeconds(!reduced)
    val wait = 0.3 + durationMs / 1000
    val since by remember(wait, reduced) { derivedStateOf { if (reduced) 1.0 else (clock.value - wait).coerceIn(-1.0, 1.0).let { if (it < 0) -1.0 else it } } }
    val done = since >= 0
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val pillStyle = heavy(15f, density, line = 1.2f)
    Row(Modifier.height(64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val k = if (!done) 0.0 else if (reduced) 1.0 else Ease.Spring(min(1.0, since / 0.55))
        val tint = if (!done) 0.0 else if (reduced) 1.0 else min(1.0, since / 0.3)
        val arrowIn = if (!done) 0.0 else if (reduced) 1.0 else ((since - 0.2) / 0.3).coerceIn(0.0, 1.0)
        val arrowDrop = if (!done) 0.0 else if (reduced) 1.0 else Ease.Spring(((since - 0.2) / 0.5).coerceIn(0.0, 1.0))
        // Once the arrow is there it bounces now and then: from 1.4 s, every 2.4 s.
        fun bounce(): Double {
            if (since < 1.0 || reduced) return 0.0
            val rest = clock.value - wait - 1.4
            return if (rest <= 0) 0.0 else BOUNCE((rest % 2.4) / 2.4)
        }
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        Box(
            Modifier
                .size((96 + (52 - 96) * k).dp, 64.dp)
                .graphicsLayer { scaleX = if (pressed) 0.95f else 1f; scaleY = if (pressed) 0.95f else 1f }
                .clickable(interactionSource = source, indication = null, onClickLabel = label, role = androidx.compose.ui.semantics.Role.Button, onClick = onNext)
                .testTag("recapNext")
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .graphicsLayer { translationY = bounce().toFloat().dp.toPx() }
                    .size((72 + (52 - 72) * k).dp, (6 + 46 * k).dp)
                    .clip(CircleShape)
                    .drawBehind {
                        val fill = if (done) 1.0 else ((clock.value - 0.3) / (durationMs / 1000)).coerceIn(0.0, 1.0)
                        drawRect(Color.White.copy(alpha = 0.22f))
                        drawRect(colors.accent.copy(alpha = tint.toFloat()))
                        drawRect(Color.White.copy(alpha = if (done) (1 - tint).toFloat() else 1f), size = Size(size.width * fill.toFloat(), size.height))
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    PokyhIcons.recapDown, null, tint = colors.accentInk,
                    modifier = Modifier
                        .requiredSize(22.dp)
                        .graphicsLayer {
                            alpha = arrowIn.toFloat()
                            translationY = -8.dp.toPx() * (1 - arrowDrop).toFloat()
                        },
                )
            }
        }
        if (done && shareLabel != null && onShare != null) {
            val full = remember(shareLabel, density) {
                with(density) { (16.dp.toPx() + 19.dp.toPx() + 8.dp.toPx() + measurer.measure(shareLabel, pillStyle, maxLines = 1, softWrap = false).size.width + 20.dp.toPx()) / this.density }
            }
            val t = if (reduced) 1.0 else min(1.0, since / 0.9)
            val w = track(at(0.0, 36.0, SPLIT_A), at(0.3, 34.0, SPLIT_B), at(0.48, 54.0, SPLIT_C), at(0.56, 52.0, SPLIT_D), at(1.0, full.toDouble()))(t)
            val h = track(at(0.0, 6.0, SPLIT_A), at(0.3, 26.0, SPLIT_B), at(0.48, 50.0, SPLIT_C), at(0.56, 52.0, SPLIT_D), at(1.0, 52.0))(t)
            val lead = track(at(0.0, -62.0, SPLIT_A), at(0.3, -16.0, SPLIT_B), at(0.48, 0.0, SPLIT_C), at(1.0, 0.0))(t)
            val iconOpacity = track(at(0.0, 0.0), at(0.34, 0.0), at(0.54, 1.0), at(1.0, 1.0))(t)
            val iconScale = track(at(0.0, 0.3), at(0.34, 0.3), at(0.54, 1.08), at(0.66, 1.0), at(1.0, 1.0))(t)
            val pillSource = remember { MutableInteractionSource() }
            val pillPressed by pillSource.collectIsPressedAsState()
            Box(
                Modifier
                    .leadInset(lead.toFloat())
                    .size(w.dp, h.dp)
                    .graphicsLayer { scaleX = if (pillPressed) 0.95f else 1f; scaleY = if (pillPressed) 0.95f else 1f }
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(interactionSource = pillSource, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onShare)
                    .semantics { contentDescription = shareLabel },
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    Modifier.wrapContentSize(Alignment.CenterStart, unbounded = true).size(full.dp, 52.dp).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        PokyhIcons.share, null, tint = rgb(0x111111),
                        modifier = Modifier.size(19.dp).graphicsLayer { alpha = iconOpacity.toFloat(); scaleX = iconScale.toFloat(); scaleY = iconScale.toFloat() },
                    )
                    Text(shareLabel, style = pillStyle, color = rgb(0x111111), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// ── The story opening out of blocks (pixelWipe.ts) ──────────────────────────

/** The story starts full of blocks in the night page's colors, which clear from the middle out, each in two steps, as pixels would. */
@Composable
internal fun PixelIris(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val reveal = 0.27
    val p = rememberProgress(0.0, reveal, true)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(((reveal + 0.05) * 1000).toLong())
        onDone()
    }
    val fill = rgb(0xFFD166)
    val alt = rgb(0x3D3488)
    Canvas(modifier.fillMaxSize().semantics { hideFromAccessibility() }) {
        val cell = ceil(size.width / 11f)
        val cols = ceil(size.width / cell).toInt()
        val rows = ceil(size.height / cell).toInt()
        val order = RecapMotion.wipeOrder(RecapMotion.WipePattern.Iris, cols, rows, 3)
        val k = p.value
        for (i in order.indices) {
            val amount = 1 - ((k - order[i] * 0.7) / 0.3).coerceIn(0.0, 1.0)
            if (amount <= 0) continue
            val side = ceil(cell * if (amount >= 0.66) 1f else 0.5f)
            val inset = floor((cell - side) / 2)
            val col = i % cols
            val row = i / cols
            drawRect(if ((col + row) % 2 == 1) alt else fill, Offset(col * cell + inset, row * cell + inset), Size(side, side))
        }
    }
}

/** Pulls an element in by [inset] dp from its start, as a negative padding would: it takes that much less room. */
internal fun Modifier.leadInset(inset: Float): Modifier = layout { m, c ->
    val p = m.measure(c)
    val dx = inset.dp.roundToPx()
    layout(max(0, p.width + dx), p.height) { p.place(dx, 0) }
}
