package dev.plattnericus.pokyh.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp

/**
 * Motion tokens. Spring "response/dampingFraction" params are translated to Compose's
 * stiffness/dampingRatio using the standard conversion `stiffness = (2*PI/response)^2`, with
 * `dampingRatio` carried over directly.
 *
 * Motion here is all short and all in service of showing what changed: content settles in on
 * first appearance ([fadeIn]), a tap answers immediately ([pressable] for whole surfaces,
 * [pressHighlight] for rows), selection changes crossfade, and pushes slide. Nothing bounces
 * decoratively and nothing runs long enough to wait on.
 */
internal fun springOf(response: Float, dampingFraction: Float) = spring<Float>(
    dampingRatio = dampingFraction,
    stiffness = ((2 * Math.PI) / response).let { (it * it).toFloat() },
)

/** Durations and springs shared by nav transitions, state flips and new components, so no call
 * site invents its own timing. */
object PokyhMotion {
    /** Press/release, a chip switching state — should feel instant. */
    const val durationFast = 140

    /** The default: nav transitions, expand/collapse, crossfades. */
    const val durationStandard = 260

    /** Reserved for a large surface moving a long way (a sheet, a full-screen overlay). */
    const val durationSlow = 400

    /** Things arriving: fast at first, then settling, never past their place. */
    val easeOut = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

}

/**
 * Press feedback for something that shouldn't move: a row inside a grouped list, a card. Fades
 * a faint scrim of the theme's text color over the surface while held, instead of scaling it.
 *
 * [pressable]'s scale is right for a standalone tile (it looks like the tile is being pushed),
 * but scaling one row of a grouped list makes it visibly break out of the card it lives in —
 * hence two press tokens, chosen by shape rather than by taste. Pass the [shape] the surface is
 * clipped to, or `null` for a square-cornered region (a row inside an already-clipped card).
 */
fun Modifier.pressHighlight(
    interactionSource: MutableInteractionSource,
    shape: androidx.compose.ui.graphics.Shape?,
): Modifier = this then PressHighlightElement(interactionSource, shape)

/** Gives way under the finger and comes back without a bounce, by the same distance whatever its size. */
fun Modifier.pressable(interactionSource: MutableInteractionSource): Modifier = this then PressScaleElement(interactionSource)

/**
 * A layer of its own: what moves in here is recorded again by itself, and not with all of the page
 * around it. For everything that draws a new picture every frame. Costs nothing on the screen: it is
 * not painted into a picture first.
 */
fun Modifier.ownLayer(): Modifier = graphicsLayer()

/** As wide as [share] of the room (0…1), asked while laying out: a growing bar composes nothing anew. */
fun Modifier.wideAs(share: () -> Float): Modifier = layout { measurable, constraints ->
    val width = (constraints.maxWidth * share().coerceIn(0f, 1f)).roundToInt()
    val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(width, child.height) { child.place(0, 0) }
}

/** [width] wide, asked while laying out: see [wideAs]. */
fun Modifier.wideBy(width: () -> Dp): Modifier = layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minWidth = width().roundToPx(), maxWidth = width().roundToPx()))
    layout(child.width, child.height) { child.place(0, 0) }
}

/** As tall as [share] of the room (0…1): see [wideAs]. */
fun Modifier.tallAs(share: () -> Float): Modifier = layout { measurable, constraints ->
    val height = (constraints.maxHeight * share().coerceIn(0f, 1f)).roundToInt()
    val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(child.width, height) { child.place(0, 0) }
}

/**
 * Draws all of this but a circle: what a page opens in, for a frame of an animation. As a ring, wide
 * enough to reach the farthest corner, which a phone's graphics draw as easily as a dot. A surface with a hole
 * cut out of it is a new shape every frame, painted anew as large as the screen.
 */
internal fun DrawScope.aroundCircle(brush: Brush, center: Offset, radius: Float) {
    val far = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y)) + 2f
    if (radius >= far) return
    val wide = far - radius
    drawCircle(brush, radius = radius + wide / 2, center = center, style = Stroke(wide))
}

/**
 * Until the screen keeps up again after something large was built or painted: [count] frames in a row
 * that came on time, or as quickly as this phone ever manages. [atMost] milliseconds at most.
 */
internal suspend fun untilSmooth(atMost: Long = 1_000, count: Int = 4) {
    val began = withFrameNanos { it }
    var last = began
    var best = Long.MAX_VALUE
    var quick = 0
    while (quick < count && last - began < atMost * 1_000_000) {
        val now = withFrameNanos { it }
        val took = now - last
        best = minOf(best, took)
        quick = if (took < maxOf(25_000_000L, best * 3 / 2)) quick + 1 else 0
        last = now
    }
}

/**
 * For what only moves slowly, before it waits for its next frame: thirty a second are enough for it.
 * [at] is the frame it just had. All of it moves in the same ones: whoever joins in between waits for the
 * others' next frame, or two that take turns would keep the screen as busy as one at full pace.
 */
internal suspend fun untilSlowFrame(at: Long) {
    if (at - slowBeat !in 0 until SLOW_FRAME) slowBeat = at
    val wait = slowBeat + SLOW_FRAME - System.nanoTime()
    if (wait > 0) delay(wait / 1_000_000 + 1)
}

/** The last frame everything slow moved in. Only the main thread moves things. */
private var slowBeat = 0L

/** A little less than two frames of a 60 Hz screen, three of 90 Hz and four of 120 Hz. */
private const val SLOW_FRAME = 28_000_000L

/**
 * While [moving], all of this is one picture that is only laid somewhere else in every frame. Its
 * parts are painted anew only when they change: however full a page is, it slides, fades and opens
 * for the same little work.
 */
fun Modifier.onePicture(moving: () -> Boolean): Modifier = graphicsLayer {
    compositingStrategy = if (moving()) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}

/** An icon whose colour changes from frame to frame: [ink] is asked while drawing, so nothing is composed anew. */
@Composable
fun InkIcon(icon: ImageVector, contentDescription: String?, size: Dp, ink: () -> Color) {
    val painter = rememberVectorPainter(icon)
    Spacer(
        Modifier.size(size)
            .semantics { if (contentDescription != null) { this.contentDescription = contentDescription; role = Role.Image } }
            .drawBehind { with(painter) { draw(this@drawBehind.size, colorFilter = ColorFilter.tint(ink())) } },
    )
}

/**
 * Whether the page around was opened by a page change: it then fades in as a whole, and a block that is
 * there from the start does not fade a second time in it ([fadeIn]). Both together left the page dark
 * for longer than the change takes.
 */
val LocalPageArrives = staticCompositionLocalOf { false }

/** The longest a block waits its turn: deep in a long list the stagger would leave a hole. */
private const val MAX_STAGGER = 120

/** The fade of a block that arrives after its page opened. */
private const val LATE_FADE = 160

/** When each page first showed something, to tell its opening from what comes later. */
private object PageOpenings {
    private const val OPENING_MS = 350L
    private val opened = java.util.WeakHashMap<Any, Long>()

    fun isLate(page: Any): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        return now - opened.getOrPut(page) { now } > OPENING_MS
    }
}

/**
 * 0→1, once, when something first appears: what [fadeIn], the counting numbers and the charts run
 * on. Remembered as saved state, so scrolling back up or returning to the page doesn't replay it.
 */
@Composable
fun rememberEntrance(
    durationMillis: Int = PokyhMotion.durationSlow,
    delayMillis: Int = 0,
    /** There at once in a page that fades in itself ([LocalPageArrives]). */
    withPage: Boolean = false,
): androidx.compose.runtime.State<Float> {
    var shown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val page = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // Scrolled to or loaded after the page opened: there at once, with a breath of a fade. Waiting
    // for its turn then left holes in the list under the finger.
    val late = remember { !shown && PageOpenings.isLate(page) }
    val arrives = LocalPageArrives.current
    val there = remember { withPage && arrives && !late }
    val progress = animateFloatAsState(
        targetValue = if (shown || there) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (late) minOf(durationMillis, LATE_FADE) else durationMillis,
            delayMillis = if (late) 0 else delayMillis.coerceAtMost(MAX_STAGGER),
            easing = PokyhMotion.easeOut,
        ),
        label = "entrance",
    )
    LaunchedEffect(Unit) { shown = true }
    return progress
}

/** Uncovers a chart from left to right, once, when it first appears. */
@Composable
fun Modifier.revealFromStart(): Modifier {
    val progress = rememberEntrance()
    return drawWithContent {
        if (progress.value >= 1f) {
            drawContent()
        } else {
            val content = this
            clipRect(right = size.width * progress.value) { content.drawContent() }
        }
    }
}

/**
 * Opacity 0→1, 10dp up into place. Blocks stagger this by `index * 30..40ms`.
 */
@Composable
fun Modifier.fadeIn(delayMillis: Int = 0): Modifier {
    val progress = rememberEntrance(durationMillis = 280, delayMillis = delayMillis, withPage = true)
    return this
        .graphicsLayer {
            // Each part by itself, not all into a picture first: a page is full of these.
            compositingStrategy = CompositingStrategy.ModulateAlpha
            alpha = progress.value
            translationY = (1f - progress.value) * 10.dp.toPx()
        }
}

/** Scale 0.9→1 and a fade, without a bounce. */
@Composable
fun Modifier.popIn(): Modifier {
    var shown by remember { mutableFloatStateOf(0f) }
    val progress by animateFloatAsState(
        targetValue = shown,
        animationSpec = springOf(response = 0.35f, dampingFraction = 1f),
        label = "popIn",
    )
    LaunchedEffect(Unit) { shown = 1f }
    return this.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = progress
        scaleX = 0.9f + progress * 0.1f
        scaleY = 0.9f + progress * 0.1f
    }
}

/**
 * The shimmer sweep every skeleton block carries — one band, one speed, app-wide.
 *
 * The band is **the theme's own text color at a low alpha**, not white. A white band was close
 * to invisible against the light theme's warm inset fill (the two are within a few percent of
 * each other) and far too bright against the dark theme's — so the same modifier read as "barely
 * moving" in one theme and "flashing" in the other. Tinting from the text ramp keeps the
 * contrast between band and track the same in both.
 *
 * It sweeps a shade slower than it used to (1.6s) and eases in and out rather than running at a
 * constant speed: a linear loop restarting at the left edge has a visible seam, and a skeleton
 * that ticks draws more attention than the content it is standing in for.
 */
fun Modifier.shimmer(shape: androidx.compose.ui.graphics.Shape = androidx.compose.ui.graphics.RectangleShape): Modifier =
    this then ShimmerElement(shape)

