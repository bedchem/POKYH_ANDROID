package dev.plattnericus.pokyh.ui.mensa

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.toArgb

/**
 * A dish served as pixel art — the web's `components/mensa/PixelPlate.tsx`: a glazed plate, lit
 * from the top left, with its shadow dithered onto the table. The dish photo fills the
 * well, cut to the plate's pixel edge (see [PHOTO_WELL]); without a photo the plate is
 * empty. Two sizes: [PlateSize.Table] for the next dish (between fork and knife, steam rising
 * in steps, the glaze glinting now and then) and [PlateSize.Plate] for the plan's rows.
 */
enum class PlateSize { Table, Plate }

private class Geometry(
    val w: Int, val h: Int, val cx: Double, val cy: Double,
    val rOut: Double, val rRim: Double, val rFood: Double,
    val shadow: Pair<Int, Int>, val shadowSoft: Pair<Int, Int>,
) {
    // The food's square on the scene, in whole pixels, centred on the plate.
    val boxX = floor(cx - rFood).toInt()
    val boxY = floor(cy - rFood).toInt()
    val boxN = ceil(cx + rFood).toInt() - boxX

    // The photo's well: inside the step down from the rim, as a square in whole pixels.
    val rWell = rRim - 1
    val wellX = floor(cx - rWell).toInt()
    val wellY = floor(cy - rWell).toInt()
    val wellN = ceil(cx + rWell).toInt() - wellX
    /** The photo's width on the scene: the well shows [PHOTO_WELL] of it each side of the middle. */
    val shot = rWell / PHOTO_WELL
}

/**
 * The dish photos are POKYH's own: a white plate from above on a transparent ground, filling
 * about 96 % of the square. Put into the pixel plate as they are, they were a small plate inside
 * the plate; so the photo fills the whole well, zoomed so its own white rim falls outside and the
 * food lies on the pixel plate (the web's PixelPlate). The share of the photo's width the well
 * shows: inside its own rim (its plate ends at 0.48).
 */
private const val PHOTO_WELL = 0.4

private val TABLE = Geometry(112, 64, 56.0, 31.0, 28.5, 23.0, 19.5, 2 to 3, 3 to 5)
private val PLATE = Geometry(36, 36, 17.0, 17.0, 15.5, 12.5, 10.5, 1 to 2, 2 to 3)

private fun geometry(size: PlateSize) = if (size == PlateSize.Table) TABLE else PLATE

// Light from the top left.
private const val LX = -0.61
private const val LY = -0.79

private fun dist(x: Int, y: Int, cx: Double, cy: Double) = hypot(x + 0.5 - cx, y + 0.5 - cy)

private fun facing(g: Geometry, x: Int, y: Int): Double {
    val dx = x + 0.5 - g.cx
    val dy = y + 0.5 - g.cy
    val d = hypot(dx, dy).takeIf { it > 0 } ?: 1.0
    return dx / d * LX + dy / d * LY
}

private enum class Tone { ShadowSoft, Shadow, Edge, Rim, RimHi, RimLo, Well, WellLo, Steel, SteelHi, SteelLo }

/** The scene's pixels per tone, back to front (as x, y pairs). */
private class Scene(val layers: List<Pair<Tone, IntArray>>)

private class LayerBuilder {
    val map = LinkedHashMap<Tone, ArrayList<Int>>()
    fun add(t: Tone, x: Int, y: Int) {
        map.getOrPut(t) { ArrayList() }.apply { add(x); add(y) }
    }
}

private fun span(rows: MutableList<IntArray>, y0: Int, y1: Int, x0: Int, x1: Int) {
    for (y in y0..y1) rows.add(intArrayOf(y, x0, x1))
}

private fun buildScene(g: Geometry, cutlery: Boolean): Scene {
    val plate = LayerBuilder()
    // Widths grow with the plate, never thinner than a pixel: a thinner band would break up.
    val k = g.rOut / 28.5
    val glaze = maxOf(2.6 * k, 1.6)
    val shade = maxOf(2 * k, 1.2)
    // Light and shade are crescents, running out to both sides instead of ending at an edge.
    fun ramp(v: Double, from: Double, to: Double) = ((v - from) / (to - from)).coerceIn(0.0, 1.0)
    for (y in 0 until g.h) for (x in 0 until g.w) {
        val d = dist(x, y, g.cx, g.cy)
        if (d <= g.rOut) {
            val f = facing(g, x, y)
            when {
                d > g.rRim -> when {
                    d > g.rOut - 1 -> plate.add(Tone.Edge, x, y)
                    d > g.rOut - 1 - glaze * ramp(f, 0.1, 0.65) -> plate.add(Tone.RimHi, x, y)
                    d > g.rOut - 1 - (g.rOut - 1 - g.rRim) * ramp(-f, 0.05, 0.75) -> plate.add(Tone.RimLo, x, y)
                    else -> plate.add(Tone.Rim, x, y)
                }
                d > g.rRim - 1 -> plate.add(if (f < -0.72) Tone.RimHi else if (f < -0.3) Tone.Rim else Tone.RimLo, x, y)
                d > g.rRim - 1 - shade * ramp(f, 0.0, 0.7) -> plate.add(Tone.WellLo, x, y)
                else -> plate.add(Tone.Well, x, y)
            }
        } else if (dist(x, y, g.cx + g.shadow.first, g.cy + g.shadow.second) <= g.rOut) {
            plate.add(Tone.Shadow, x, y)
        } else if (dist(x, y, g.cx + g.shadowSoft.first, g.cy + g.shadowSoft.second) <= g.rOut + 0.5 && (x + y) % 2 == 0) {
            plate.add(Tone.ShadowSoft, x, y)
        }
    }
    val order = listOf(Tone.ShadowSoft, Tone.Shadow, Tone.Edge, Tone.Rim, Tone.RimHi, Tone.RimLo, Tone.Well, Tone.WellLo)
    val layers = order.mapNotNull { t -> plate.map[t]?.let { t to it.toIntArray() } }.toMutableList()
    if (!cutlery) return Scene(layers)

    fun piece(rows: List<IntArray>, gaps: Set<Long>, extraHi: List<Pair<Int, Int>>): List<Pair<Tone, IntArray>> {
        fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
        val filled = LinkedHashSet<Long>()
        for (r in rows) for (x in r[1]..r[2]) if (key(x, r[0]) !in gaps) filled.add(key(x, r[0]))
        val b = LayerBuilder()
        for (k2 in filled) {
            val x = (k2 shr 32).toInt()
            val y = k2.toInt()
            when {
                key(x - 1, y) !in filled -> b.add(Tone.SteelHi, x, y)
                key(x + 1, y) !in filled -> b.add(Tone.SteelLo, x, y)
                else -> b.add(Tone.Steel, x, y)
            }
            if (key(x + 1, y + 1) !in filled) b.add(Tone.Shadow, x + 1, y + 1)
        }
        for ((x, y) in extraHi) b.add(Tone.SteelHi, x, y)
        return listOf(Tone.Shadow, Tone.Steel, Tone.SteelHi, Tone.SteelLo).mapNotNull { t -> b.map[t]?.let { t to it.toIntArray() } }
    }

    // Four tines with three gaps, rounded tips.
    val fork = mutableListOf(intArrayOf(4, 8, 8), intArrayOf(4, 10, 10), intArrayOf(4, 12, 12), intArrayOf(4, 14, 14))
    span(fork, 5, 15, 8, 14)
    val gaps = HashSet<Long>()
    for (y in 5..15) for (x in listOf(9, 11, 13)) gaps.add((x.toLong() shl 32) or y.toLong())
    span(fork, 16, 18, 8, 14); span(fork, 19, 20, 9, 13); span(fork, 21, 23, 10, 12)
    span(fork, 24, 36, 10, 12); span(fork, 37, 38, 9, 13); span(fork, 39, 57, 9, 13)
    fork.add(intArrayOf(58, 10, 12))
    // A table knife from above: a curved edge on the left, a straight back.
    val knife = mutableListOf(intArrayOf(4, 101, 102), intArrayOf(5, 100, 102), intArrayOf(6, 99, 102))
    span(knife, 7, 30, 98, 102); span(knife, 31, 32, 97, 103); span(knife, 33, 57, 98, 102)
    knife.add(intArrayOf(58, 99, 101))
    // A long light along the blade and one down the fork's handle.
    layers += piece(fork, gaps, (41..54).map { 11 to it })
    layers += piece(knife, emptySet(), (9..27).map { 100 to it })
    return Scene(layers)
}

private val scenes = HashMap<PlateSize, Scene>()
private fun sceneFor(size: PlateSize) = scenes.getOrPut(size) { buildScene(geometry(size), size == PlateSize.Table) }

/**
 * The plate and table as one bitmap, per size and theme: drawn once, then scaled with no
 * smoothing. Drawing every pixel as its own rectangle on every frame (the steam animates) made
 * the Mensa crawl with a plate per dish.
 */
private val sceneImages = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()
private fun sceneImage(size: PlateSize, dark: Boolean, g: Geometry, scene: Scene, tones: PlateTones): ImageBitmap =
    sceneImages.getOrPut("$size-$dark") {
        val px = IntArray(g.w * g.h)
        for ((tone, pts) in scene.layers) {
            val c = tones.map.getValue(tone).toArgb()
            var i = 0
            while (i < pts.size) {
                val x = pts[i]
                val y = pts[i + 1]
                if (x in 0 until g.w && y in 0 until g.h) px[y * g.w + x] = c
                i += 2
            }
        }
        Bitmap.createBitmap(px, g.w, g.h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

/** The well's outline in whole pixels, so the photo keeps the plate's pixel edge. */
private class WellShape(private val g: Geometry) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val n = g.wellN
        val s = size.width / n
        val path = Path()
        for (y in 0 until n) {
            var x0 = -1
            var x1 = -1
            for (x in 0 until n) if (dist(x + g.wellX, y + g.wellY, g.cx, g.cy) <= g.rWell) { if (x0 < 0) x0 = x; x1 = x }
            if (x0 < 0) continue
            path.addRect(androidx.compose.ui.geometry.Rect(x0 * s, y * s, (x1 + 1) * s, (y + 1) * s))
        }
        return Outline.Generic(path)
    }
}

private class PlateTones(val map: Map<Tone, Color>, val steam: Color, val spark: Color)

private val LightTones = PlateTones(
    mapOf(
        Tone.Rim to Color(0xFFF4F1EB), Tone.RimHi to Color(0xFFFFFFFF), Tone.RimLo to Color(0xFFDDD6CB), Tone.Edge to Color(0xFFC2B8A9),
        Tone.Well to Color(0xFFECE7DF), Tone.WellLo to Color(0xFFD6CEC1), Tone.Shadow to Color(60, 40, 20, (0.17 * 255).toInt()),
        Tone.ShadowSoft to Color(60, 40, 20, (0.1 * 255).toInt()), Tone.Steel to Color(0xFFC9CCD3), Tone.SteelHi to Color(0xFFF6F7F9),
        Tone.SteelLo to Color(0xFF8E939D),
    ),
    steam = Color(140, 132, 122, (0.5 * 255).toInt()),
    spark = Color(0xFFFFD86B),
)

private val DarkTones = PlateTones(
    mapOf(
        Tone.Rim to Color(0xFF3E3E46), Tone.RimHi to Color(0xFF5B5B65), Tone.RimLo to Color(0xFF2D2D34), Tone.Edge to Color(0xFF27272D),
        Tone.Well to Color(0xFF36363D), Tone.WellLo to Color(0xFF28282E), Tone.Shadow to Color(0, 0, 0, (0.45 * 255).toInt()),
        Tone.ShadowSoft to Color(0, 0, 0, (0.28 * 255).toInt()), Tone.Steel to Color(0xFFA9AEB7), Tone.SteelHi to Color(0xFFE6E8ED),
        Tone.SteelLo to Color(0xFF686E78),
    ),
    steam = Color(255, 255, 255, (0.34 * 255).toInt()),
    spark = Color(0xFFFFFFFF),
)

// The steam's three wisps and the glaze's sparkles (the web's SVG paths), as pixels.
private val WISPS = listOf(
    listOf(50 to 13, 51 to 11, 51 to 9, 50 to 7),
    listOf(56 to 12, 55 to 10, 56 to 8, 57 to 6, 56 to 4),
    listOf(62 to 13, 61 to 11, 61 to 9, 62 to 7),
)
private val SPARK = listOf(35 to 9, 34 to 10, 35 to 10, 36 to 10, 35 to 11)
private val SPARK_LATE = listOf(76 to 52)

/**
 * A dish on its pixel plate, [size] wide as the space allows (the web's aspect ratio). [photo]
 * (when there is one) lies in the well; until it has loaded, and without one, the plate is empty.
 */
@Composable
fun PixelPlate(
    modifier: Modifier = Modifier,
    size: PlateSize = PlateSize.Table,
    photo: String? = null,
) {
    val g = geometry(size)
    val scene = sceneFor(size)
    val tones = if (PokyhTheme.colors.isDark) DarkTones else LightTones
    val reduced = rememberReducedMotion()
    val table = size == PlateSize.Table
    // The steam and the glints run on their own clock, in steps as on the web (a tick every
    // 100 ms is all they move in — not every frame).
    var clock by remember { mutableLongStateOf(0L) }
    if (table && !reduced) {
        LaunchedEffect(Unit) {
            val start = System.nanoTime()
            while (true) {
                clock = (System.nanoTime() - start) / 1_000_000
                kotlinx.coroutines.delay(100)
            }
        }
    }
    val base = sceneImage(size, PokyhTheme.colors.isDark, g, scene, tones)
    var photoShown by remember(photo) { mutableStateOf(false) }

    BoxWithConstraints(modifier.aspectRatio(g.w.toFloat() / g.h)) {
        val unit = maxWidth / g.w
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.width / g.w
            fun px(x: Int, y: Int, color: Color, dy: Float = 0f) =
                drawRect(color, topLeft = Offset(x * s, (y + dy) * s), size = Size(s + 0.5f, s + 0.5f))
            drawImage(
                base,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(g.w, g.h),
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.None,
            )
            if (table) {
                val t = clock
                // Wisps: 2.8 s each, in 7 steps, rising from 2 px below to 5 px above, fading.
                if (photoShown) WISPS.forEachIndexed { w, pts ->
                    val phase = ((t - w * 900L).mod(2800L)) / 2800.0
                    val step = floor(phase * 7) / 7
                    val alpha = when {
                        reduced -> 0.0
                        step < 0.2 -> step / 0.2
                        step < 0.7 -> 1 - (step - 0.2) / 0.5 * 0.2
                        else -> 0.8 * (1 - (step - 0.7) / 0.3)
                    }
                    val dy = (2 - 7 * step).toFloat()
                    if (alpha > 0.01) for ((x, y) in pts) px(x, y, tones.steam.copy(alpha = tones.steam.alpha * alpha.toFloat()), dy)
                }
                // The glaze catches the light: on for a moment every 4 s.
                fun sparkOn(delay: Long) = !reduced && ((t - delay).mod(4000L)) in 0L..260L && t >= delay
                if (sparkOn(800)) for ((x, y) in SPARK) px(x, y, tones.spark)
                if (sparkOn(2600)) for ((x, y) in SPARK_LATE) px(x, y, tones.spark)
            }
        }
        if (!photo.isNullOrBlank()) {
            // The photo fills the well up to the step down from the rim, cut to its pixel edge.
            Box(
                Modifier
                    .offset(x = unit * g.wellX, y = unit * g.wellY)
                    .size(unit * g.wellN)
                    .clip(WellShape(g)),
            ) {
                AsyncImage(
                    model = dev.plattnericus.pokyh.core.images.DishImages.url(photo, if (table) dev.plattnericus.pokyh.core.images.DishImages.TABLE else dev.plattnericus.pokyh.core.images.DishImages.PLATE),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    onSuccess = { photoShown = true },
                    onError = { photoShown = false },
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(x = unit * (g.cx - g.wellX - g.shot / 2).toFloat(), y = unit * (g.cy - g.wellY - g.shot / 2).toFloat())
                        .requiredSize(unit * g.shot.toFloat()),
                )
            }
        }
    }
}
