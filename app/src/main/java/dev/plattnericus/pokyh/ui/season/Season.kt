package dev.plattnericus.pokyh.ui.season

import dev.plattnericus.pokyh.ui.theme.untilSlowFrame
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.LocalArtStyle
import dev.plattnericus.pokyh.core.art.LocalSeason
import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Ease
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.FALLING_PRESENTS
import dev.plattnericus.pokyh.ui.clean.HAT_ALONE
import dev.plattnericus.pokyh.ui.clean.santaFlight
import dev.plattnericus.pokyh.ui.components.ArtSwitch
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelLayer
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.SANTA
import dev.plattnericus.pokyh.ui.pixel.presentSprite
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.pixel.santaHatSprite
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.ownLayer
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.floatingSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The seasonal look the admins switch on for everybody (`GET /site`) and an account can switch off: the
// website's components/season. Snow behind the pages, the hat on the logo (ui/stage, PokyhMark), Santa
// who flies once across the screen, and a note that tells where to turn it off.

// ── Snow ─────────────────────────────────────────────────────────────────────

private class Flake(var x: Float, var y: Float, val r: Int, val speed: Float, val sway: Float, var phase: Float, val alpha: Float)

/** One pixel of a flake in the pixel style, in dp. */
private const val P = 2f

/** A phone that has little to spare, or saves its battery, keeps its pages still. */
internal fun Context.spare(): Boolean =
    getSystemService(ActivityManager::class.java)?.isLowRamDevice != true && getSystemService(PowerManager::class.java)?.isPowerSaveMode != true

/**
 * A few slow flakes behind everything while the Christmas theme is on. Drawn at half the screen's
 * pace, which slow snow does not show, and gone for good if this phone can't keep up with it.
 */
@Composable
fun Snowfall(modifier: Modifier = Modifier) {
    if (LocalSeason.current != Season.Christmas || rememberReducedMotion()) return
    val context = LocalContext.current
    var falls by remember { mutableStateOf(context.spare()) }
    if (!falls) return
    val clean = LocalArtStyle.current == ArtStyle.Clean
    val dark = PokyhTheme.colors.isDark
    val tone = if (dark) Color.White else Color(150, 164, 210)
    val flakes = remember { ArrayList<Flake>() }
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var last = 0L
        var late = 0
        var asked = 0L
        while (true) {
            withFrameNanos { now ->
                // Later than asked for, again and again: this phone has better things to do.
                if (last != 0L && now - last in 55_000_000L..1_000_000_000L) late++ else if (late > 0) late--
                last = now
                clock.longValue = now
            }
            if (late > 24) { falls = false; break }
            // The battery saver switched on meanwhile.
            if (last - asked > 5_000_000_000L) {
                asked = last
                if (!context.spare()) { falls = false; break }
            }
            untilSlowFrame(last)
        }
    }
    val drawn = remember { longArrayOf(0L, 0L) }
    Canvas(modifier.fillMaxSize().ownLayer()) {
        val now = clock.longValue
        if (drawn[1] == 0L) drawn[1] = now
        // It begins to snow; the flakes are not all there at once.
        val begun = ((now - drawn[1]) / 9e8f).coerceIn(0f, 1f)
        val dt = if (drawn[0] == 0L) 0f else ((now - drawn[0]) / 1e9f).coerceIn(0f, 0.08f)
        drawn[0] = now
        val w = size.width / density
        val h = size.height / density
        fun spawn(anywhere: Boolean) = Flake(
            x = Random.nextFloat() * w, y = if (anywhere) Random.nextFloat() * h else -6f,
            r = if (Random.nextFloat() < 0.55f) 1 else if (Random.nextFloat() < 0.6f) 2 else 3,
            speed = 14 + Random.nextFloat() * 22, sway = 6 + Random.nextFloat() * 14,
            phase = Random.nextFloat() * 2 * PI.toFloat(), alpha = 0.35f + Random.nextFloat() * 0.45f,
        )
        val count = (w * h / 30_000).roundToInt().coerceIn(14, 56)
        while (flakes.size > count) flakes.removeAt(flakes.lastIndex)
        while (flakes.size < count) flakes += spawn(anywhere = true)
        for (i in flakes.indices) {
            val f = flakes[i]
            f.y += f.speed * dt
            f.phase += dt * 0.9f
            if (f.y - 3 * P > h) flakes[i] = spawn(anywhere = false)
            val color = tone.copy(alpha = begun * if (dark) f.alpha else (f.alpha * 1.15f).coerceAtMost(1f))
            val x = f.x + sin(f.phase) * f.sway
            if (clean) {
                drawCircle(color, radius = (0.7f + f.r * 0.9f) * density, center = Offset(x * density, f.y * density))
                continue
            }
            // On the pixel grid, so the flakes stay crisp.
            val gx = (x / P).roundToInt() * P
            val gy = (f.y / P).roundToInt() * P
            fun dot(dx: Float, dy: Float, tw: Float, th: Float) = drawRect(color, Offset((gx + dx) * density, (gy + dy) * density), Size(tw * density, th * density))
            when (f.r) {
                1 -> dot(0f, 0f, P, P)
                2 -> dot(0f, 0f, 2 * P, 2 * P)
                else -> { dot(0f, -P, P, 3 * P); dot(-P, 0f, P, P); dot(P, 0f, P, P) }
            }
        }
    }
}

// ── The hat on the logo ─────────────────────────────────────────────────────

/** The hat by itself, 17 × 12. */
@Composable
fun SantaHat(modifier: Modifier = Modifier) {
    ArtSwitch(
        modifier,
        pixel = { PixelArt(remember { PixelScene(17, 12, listOf(PixelLayer(santaHatSprite()))) }, clip = false) },
        clean = { CleanArt(HAT_ALONE, clip = false) },
    )
}

/** Where it sits on a square logo: tilted onto its top right corner (the website's SeasonalLogo). */
fun Modifier.hatOnLogo(): Modifier = layout { measurable, constraints ->
    val side = constraints.maxWidth
    val hat = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (side * 0.7f).roundToInt()))
    layout(side, side) {
        hat.placeWithLayer((side * 0.55f).roundToInt(), (side * -0.28f).roundToInt()) {
            rotationZ = 18f
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.324f, 0.708f)
        }
    }
}

// ── Santa ────────────────────────────────────────────────────────────────────

/** One flight at a time, whoever sends him. */
object Santa {
    private val _flight = MutableStateFlow<Long?>(null)
    val flight: StateFlow<Long?> = _flight.asStateFlow()

    fun fly() { _flight.compareAndSet(null, System.nanoTime()) }

    internal fun land() { _flight.value = null }
}

/** How long he takes across (s), and when the presents drop (as parts of the flight). */
private const val FLIGHT = 8.5f
private val DROPS = floatArrayOf(0.3f, 0.55f, 0.78f)
private const val FALL = 2.4f

/** dp per pixel of the drawing. */
private const val PIXEL = 1.5f
private const val CLEAN = 1.8f

private val SNOW_EASE = Ease(0.3, 0.2, 0.6, 1.0)
private val DROP_EASE = Ease(0.45, 0.0, 0.75, 0.6)

/** Snow off the runners. */
private class Spray(val x: Float, val y: Float, val dx: Float, val dy: Float, val size: Float, val from: Float, val life: Float)

/** Where he flies, over everything and in nobody's way. */
@Composable
fun SantaSky() {
    val flight by Santa.flight.collectAsStateWithLifecycle()
    flight?.let { key(it) { Sky() } }
}

@Composable
private fun Sky() {
    val still = rememberReducedMotion()
    val clean = LocalArtStyle.current == ArtStyle.Clean
    val dark = PokyhTheme.colors.isDark
    val px = if (clean) CLEAN else PIXEL
    val density = LocalDensity.current.density
    var t by remember { mutableStateOf(0f) }
    var gallop by remember { mutableIntStateOf(0) }
    val spray = remember { ArrayList<Spray>() }
    val dropped = remember { arrayOfNulls<Offset>(DROPS.size) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val vw = maxWidth.value
        val vh = maxHeight.value
        // The top quarter: the drawing's top between 4 % and 10 % of the height.
        val top = remember { vh * (0.04f + Random.nextFloat() * 0.06f) }
        val w = SANTA.w * px
        fun at(time: Float): Offset {
            if (still) return Offset((vw - w) / 2, top)
            val u = (time / FLIGHT).coerceIn(0f, 1f)
            // Mostly steady, a little slower in and out; climbing from the left, with a slow swell.
            val s = 0.8f * u + 0.2f * (u * u * (3 - 2 * u))
            val climb = 50 * (1 - u) * (1 - u) - 12 * u
            return Offset(-w - 24 + (vw + w + 48) * s, top + climb + 6 * sin(2 * PI.toFloat() * u * 1.5f))
        }
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            var snowAt = 0f
            val end = if (still) 2.6f else FLIGHT + 0.1f
            while (t < end) {
                withFrameNanos { now ->
                    val time = (now - start) / 1e9f
                    val p = at(time)
                    gallop = ((time % 0.52f) / 0.13f).toInt().coerceIn(0, 3)
                    if (!still) {
                        spray.removeAll { time - it.from > it.life }
                        if (time - snowAt > 0.055f && p.x > -w * 0.6f && p.x < vw) {
                            snowAt = time
                            repeat(1 + Random.nextInt(2)) {
                                spray += Spray(
                                    x = p.x + (-2 + Random.nextFloat() * 16 - SANTA.x) * px, y = p.y + (31 - SANTA.y) * px,
                                    dx = -30 + Random.nextFloat() * 24, dy = 50 + Random.nextFloat() * 70,
                                    size = if (clean) 3 + Random.nextFloat() * 3 else if (Random.nextFloat() < 0.3f) 4f else 2f,
                                    from = time, life = 1.3f + Random.nextFloat() * 1.1f,
                                )
                            }
                        }
                        DROPS.forEachIndexed { i, u -> if (dropped[i] == null && time / FLIGHT >= u) dropped[i] = Offset(p.x + (7 - SANTA.x) * px, p.y + (2 - SANTA.y) * px) }
                    }
                    t = time
                }
            }
            Santa.land()
        }
        Canvas(Modifier.fillMaxSize().ownLayer()) {
            val time = t
            val color = if (dark) Color.White else Color(0xFFC9D3EE)
            for (f in spray) {
                val p = ((time - f.from) / f.life).coerceIn(0f, 1f)
                val e = SNOW_EASE(p.toDouble()).toFloat()
                val alpha = if (e < 0.6f) 0.95f - 0.25f * e / 0.6f else 0.7f * (1 - (e - 0.6f) / 0.4f)
                val x = (f.x + f.dx * e) * density
                val y = (f.y + f.dy * e) * density
                if (clean) drawCircle(color, f.size / 2 * density, Offset(x, y), alpha = alpha) else drawRect(color, Offset(x, y), Size(f.size * density, f.size * density), alpha = alpha)
            }
        }
        if (!still) repeat(DROPS.size) { i ->
            Box(
                Modifier.size((7 * px).dp).graphicsLayer {
                    val s = t - DROPS[i] * FLIGHT
                    val from = dropped[i]
                    if (from == null || s < 0) { alpha = 0f; return@graphicsLayer }
                    val e = DROP_EASE((s / FALL).coerceIn(0f, 1f).toDouble()).toFloat()
                    translationX = (from.x - 60 * e) * density
                    translationY = (from.y + vh * 0.45f * e) * density
                    alpha = if (e < 0.75f) 1f else (1 - e) / 0.25f
                },
            ) {
                if (clean) CleanArt(FALLING_PRESENTS[i], clip = false)
                else PixelArt(remember { PixelScene(7, 7, listOf(PixelLayer(presentSprite(listOf("rd", "gn", "wt")[i]))), x0 = -1, y0 = -1) }, clip = false)
            }
        }
        Box(
            Modifier.width(w.dp).graphicsLayer {
                val p = at(t)
                translationX = p.x * density
                translationY = p.y * density
                // Without motion he is only there for a moment, in the middle.
                alpha = if (!still) 1f else { val q = t / 2.6f; if (q < 0.15f) q / 0.15f else if (q > 0.75f) ((1 - q) / 0.25f).coerceAtLeast(0f) else 1f }
            },
        ) {
            if (clean) CleanArt(remember { santaFlight(SANTA.w.toFloat(), SANTA.h.toFloat(), SANTA.x.toFloat(), SANTA.y.toFloat()) }, clip = false)
            else {
                val frames = remember {
                    List(4) { f ->
                        // The sleigh follows the reindeer: a pixel up, a pixel down.
                        PixelScene(SANTA.w, SANTA.h, listOf(PixelLayer(SANTA.reins[f])) + SANTA.deer.map { PixelLayer(it[f]) } + PixelLayer(SANTA.sleigh, dy = if (f == 1 || f == 2) 1 else 0), x0 = SANTA.x, y0 = SANTA.y)
                    }
                }
                PixelArt(frames[if (still) 0 else gallop], clip = false, animate = false)
            }
        }
    }
}

// ── The note ─────────────────────────────────────────────────────────────────

private const val SEEN = "season_tip"

/** Once on this phone, a moment after the app is up: that the look is on, and the way to its switch. */
@Composable
fun SeasonTip(onShow: () -> Unit, modifier: Modifier = Modifier) {
    if (LocalSeason.current != Season.Christmas) return
    val context = LocalContext.current
    val store = remember { context.getSharedPreferences("pokyh_season", Context.MODE_PRIVATE) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (store.getBoolean(SEEN, false)) return@LaunchedEffect
        delay(1500)
        open = true
        store.edit().putBoolean(SEEN, true).apply()
        // Long enough to be read, then out of the way by itself.
        delay(9000)
        open = false
    }
    androidx.compose.animation.AnimatedVisibility(
        open, modifier,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(260)) { it / 3 },
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)),
    ) {
        val t = strings().settings
        Row(
            Modifier
                .padding(20.dp)
                .widthIn(max = 480.dp)
                .floatingSurface(shape = PokyhShapes.xl, color = PokyhTheme.colors.menu)
                .clickable { open = false; onShow() }
                .padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SantaHat(Modifier.width(36.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.seasonTip, style = PokyhType.footnote, color = PokyhTheme.colors.textPrimary)
                Text(t.seasonTipAction, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.accentText)
            }
            PokyhIconButton(PokyhIcons.close, strings().common.close, onClick = { open = false }, tint = PokyhTheme.colors.textTertiary, size = 44.dp, iconSize = 16.dp)
        }
    }
}
