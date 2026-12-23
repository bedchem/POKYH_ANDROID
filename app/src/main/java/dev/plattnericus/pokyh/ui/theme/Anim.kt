package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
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
private fun springOf(response: Float, dampingFraction: Float) = spring<Float>(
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

    /** Quick, without a bounce — press feedback, small state flips. */
    fun springSnappy() = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

    /** Slower, more settled — nav transitions, larger surfaces. */
    fun springSmooth() = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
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
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val colors = PokyhTheme.colors
    val alpha by animateFloatAsState(
        targetValue = if (pressed) if (colors.isDark) 0.07f else 0.045f else 0f,
        animationSpec = tween(durationMillis = PokyhMotion.durationFast),
        label = "pressHighlight",
    )
    val scrim = colors.textPrimary.copy(alpha = alpha)
    drawWithContent {
        drawContent()
        if (alpha <= 0f) return@drawWithContent
        if (shape == null) {
            drawRect(color = scrim)
        } else {
            val outline = shape.createOutline(size, layoutDirection, this)
            when (outline) {
                is androidx.compose.ui.graphics.Outline.Generic -> drawPath(outline.path, scrim)
                is androidx.compose.ui.graphics.Outline.Rounded ->
                    drawPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }, scrim)
                is androidx.compose.ui.graphics.Outline.Rectangle -> drawRect(color = scrim)
            }
        }
    }
}

/** Gives a little under the finger and comes back without a bounce. [to] is nearer 1 for a wide
 * surface ([PressCard]): the same share of a whole card is a much longer way. */
fun Modifier.pressable(interactionSource: MutableInteractionSource, to: Float = 0.97f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) to else 1f,
        animationSpec = springOf(response = 0.26f, dampingFraction = 1f),
        label = "pressable",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** How far a card or a row across the screen gives way when pressed. */
const val PressCard = 0.985f

/** The longest a block waits its turn: deep in a long list the stagger would leave a hole. */
private const val MAX_STAGGER = 200

/**
 * 0→1, once, when something first appears: what [fadeIn], the counting numbers and the charts run
 * on. Remembered as saved state, so scrolling back up or returning to the page doesn't replay it.
 */
@Composable
fun rememberEntrance(durationMillis: Int = PokyhMotion.durationSlow, delayMillis: Int = 0): androidx.compose.runtime.State<Float> {
    var shown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val progress = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = durationMillis, delayMillis = delayMillis.coerceAtMost(MAX_STAGGER), easing = PokyhMotion.easeOut),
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
    val progress = rememberEntrance(durationMillis = 340, delayMillis = delayMillis)
    return this
        .graphicsLayer {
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
        alpha = progress
        scaleX = 0.9f + progress * 0.1f
        scaleY = 0.9f + progress * 0.1f
    }
}

/**
 * 16dp in from the right, scale 0.96→1 anchored trailing, without a bounce. Used for the year-picker menu label
 * appearing top-right in Grades/Absences/Classreg.
 */
@Composable
fun Modifier.slideInTrailing(): Modifier {
    var shown by remember { mutableFloatStateOf(0f) }
    val progress by animateFloatAsState(
        targetValue = shown,
        animationSpec = springOf(response = 0.4f, dampingFraction = 1f),
        label = "slideInTrailing",
    )
    LaunchedEffect(Unit) { shown = 1f }
    return this.graphicsLayer {
        alpha = progress
        translationX = (1f - progress) * 16.dp.toPx()
        scaleX = 0.96f + progress * 0.04f
        scaleY = 0.96f + progress * 0.04f
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f) // trailing anchor
    }
}

/**
 * `.slideIn(active:)` — externally driven (bound to a boolean), animates once when it flips,
 * not on every data refresh. x 90dp→0, scale 0.65→1, rotation 14°→0 anchored trailing.
 */
@Composable
fun Modifier.slideIn(active: Boolean): Modifier {
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = springOf(response = 0.6f, dampingFraction = 0.48f),
        label = "slideIn",
    )
    return this.graphicsLayer {
        alpha = progress
        translationX = (1f - progress) * 90.dp.toPx()
        scaleX = 0.65f + progress * 0.35f
        scaleY = 0.65f + progress * 0.35f
        rotationZ = (1f - progress) * 14f
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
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
@Composable
fun Modifier.shimmer(): Modifier = composed {
    var widthPx by remember { mutableFloatStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            RepeatMode.Restart,
        ),
        label = "shimmerPhase",
    )
    val colors = PokyhTheme.colors
    val band = colors.textPrimary.copy(alpha = if (colors.isDark) 0.07f else 0.055f)
    this
        .onGloballyPositioned { widthPx = it.size.width.toFloat() }
        .drawWithShimmer(phase, widthPx, band)
}

private fun Modifier.drawWithShimmer(phase: Float, widthPx: Float, band: Color): Modifier = composed {
    drawWithContent {
        drawContent()
        if (widthPx <= 0f) return@drawWithContent
        val bandWidth = widthPx * 1.5f
        val x = phase * bandWidth
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, band, Color.Transparent),
                start = Offset(x, 0f),
                end = Offset(x + bandWidth, 0f),
            ),
        )
    }
}

/** Theme light/dark crossfade duration — wired up in the redesign's motion pass to crossfade
 * colors when the Profile "Erscheinungsbild" setting changes at runtime, instead of hard-cutting. */
val ThemeCrossfadeDurationMillis = 220
