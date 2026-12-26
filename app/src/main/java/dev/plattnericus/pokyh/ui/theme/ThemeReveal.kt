package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.layer.CompositingStrategy
import dev.plattnericus.pokyh.core.calm.Calm
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import androidx.compose.ui.platform.LocalConfiguration
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** As long as on the website (ThemeProvider.toggleWithRipple). */
private const val REVEAL_MS = 700

val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealState?> { null }

/**
 * The website's light/dark change: the new colours grow as a circle from the spot that was
 * tapped. A picture of the window as it was lies on top and the circle opens in it, so the whole
 * screen changes in one move, however much is on it. Changed again while one still grows, the next
 * circle opens over it and the first runs on to its end behind it.
 *
 * Goes around everything a window shows: the app's, and the picture menu's, which has its own.
 */
@Composable
fun ThemeReveal(content: @Composable () -> Unit) {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val window = { (view.parent as? DialogWindowProvider)?.window ?: context.activity()?.window }
    val reveal = remember(view, scope) { ThemeRevealState(scope, window) }
    // The clock and the battery as the app's own theme needs them; by itself the system follows its own.
    // Every change of the window (the phone's own theme, turned on its side, unfolded) makes it do so again.
    val dark = PokyhTheme.colors.isDark
    LaunchedEffect(view, dark, LocalConfiguration.current) {
        window()?.let {
            WindowCompat.getInsetsController(it, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    // One picture while the circle grows, however much is on the page.
    val layer = rememberGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
    reveal.layer = layer
    CompositionLocalProvider(LocalThemeReveal provides reveal) {
        Box(Modifier.onGloballyPositioned { reveal.origin = it.positionInWindow() }, propagateMinConstraints = true) {
            Box(
                // Only while a circle grows: a second one then needs the page without the first over it.
                Modifier.drawWithContent {
                    if (reveal.circles.isEmpty()) drawContent()
                    else {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }
                },
                propagateMinConstraints = true,
            ) { content() }
            if (reveal.circles.isNotEmpty()) {
                val hole = remember { Path() }
                // By itself: otherwise every frame records the whole page under it, too.
                Canvas(Modifier.matchParentSize().ownLayer()) {
                    fun open(circle: ThemeCircle): Path {
                        val centre = circle.centre - reveal.origin
                        val far = hypot(maxOf(centre.x, size.width - centre.x), maxOf(centre.y, size.height - centre.y))
                        hole.rewind()
                        hole.addOval(Rect(centre, far * circle.progress.value))
                        return hole
                    }
                    // In the newest circle is the page itself. Around it, from the oldest on: the page as
                    // it was, and in each circle the page as it was before the next.
                    val circles = reveal.circles
                    circles.singleOrNull()?.let { only ->
                        val centre = only.centre - reveal.origin
                        val far = hypot(maxOf(centre.x, size.width - centre.x), maxOf(centre.y, size.height - centre.y))
                        aroundCircle(only.before.brush, centre, far * only.progress.value)
                        return@Canvas
                    }
                    clipPath(open(circles.last()), ClipOp.Difference) {
                        circles.forEachIndexed { i, circle ->
                            if (i == 0) drawImage(circle.before.image, topLeft = circle.before.at)
                            else clipPath(open(circles[i - 1])) { drawImage(circle.before.image, topLeft = circle.before.at) }
                        }
                    }
                }
            }
        }
    }
}

/** The page in one theme, and where it lies in the box around it. */
internal class ThemePicture(val image: ImageBitmap, val at: Offset) {
    /** The picture as a colour to draw with, where it lies. */
    val brush: Brush by lazy {
        ShaderBrush(ImageShader(image).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(at.x, at.y) }) })
    }
}

/** One circle: the page as it looked before, where it opens, and how far it is. */
internal class ThemeCircle(val before: ThemePicture, val centre: Offset) {
    val progress = Animatable(0f)
}

@Stable
class ThemeRevealState internal constructor(private val scope: CoroutineScope, private val window: () -> Window?) {
    /** The circles growing now, the oldest first. */
    internal val circles = mutableStateListOf<ThemeCircle>()
    internal var origin = Offset.Zero
    internal var layer: GraphicsLayer? = null

    /** The pages photographed since the first of these circles, by theme: going back and forth takes none twice. */
    private val pictures = HashMap<Any, ThemePicture>()
    private val turn = Mutex()

    /**
     * Plays [change], away from the theme it is [now] when its turn comes, as a circle from [from] (in the window). Several in a
     * row wait only until the other's colours are on the screen; every circle runs to its end.
     */
    fun play(from: Offset, now: () -> Any, change: () -> Unit) {
        scope.launch {
            var mine: ThemeCircle? = null
            Calm.began()
            try {
                turn.withLock {
                    val theme = now()
                    val picture = pictures[theme] ?: picture()?.also { pictures[theme] = it }
                    if (picture != null) {
                        mine = ThemeCircle(picture, from).also { circles += it }
                        // First the picture is up, then everything under it changes, then the circle opens.
                        withFrameNanos {}
                    }
                    change()
                    if (picture != null) untilSmooth(atMost = 500, count = 3)
                }
                mine?.progress?.animateTo(1f, tween(REVEAL_MS, easing = EaseOutCubic))
            } finally {
                Calm.ended()
                // It covers all there was before it.
                val at = circles.indexOf(mine)
                if (at >= 0) circles.removeRange(0, at + 1)
                if (circles.isEmpty()) pictures.clear()
            }
        }
    }

    /** The page as it is now, without the circles over it. */
    private suspend fun picture(): ThemePicture? {
        if (circles.isNotEmpty()) {
            val page = try {
                layer?.toImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (page != null) return ThemePicture(page, Offset.Zero)
        }
        return window()?.let { photograph(it) }?.let { ThemePicture(it, -origin) }
    }
}

private suspend fun photograph(window: Window): ImageBitmap? {
    val root = window.decorView
    if (!root.isAttachedToWindow || root.width <= 0 || root.height <= 0) return null
    val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    val taken = withTimeoutOrNull(250) {
        suspendCancellableCoroutine { done ->
            try {
                PixelCopy.request(window, picture, { if (done.isActive) done.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
            } catch (_: IllegalArgumentException) {
                // The window has nothing on the screen (any more).
                done.resume(false)
            }
        }
    }
    return if (taken == true) picture.asImageBitmap() else null
}

internal tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Where a finger last came down on something, for the circle to open from there. */
@Stable
class TapSpot internal constructor() {
    internal var place: LayoutCoordinates? = null
    internal var finger: Offset? = null

    /** In the window; the middle when it was pressed without a finger (a screen reader, a keyboard). */
    val inWindow: Offset
        get() = place?.takeIf { it.isAttached }?.let { it.localToWindow(finger ?: Offset(it.size.width / 2f, it.size.height / 2f)) } ?: Offset.Zero
}

@Composable
fun rememberTapSpot(): TapSpot = remember { TapSpot() }

fun Modifier.tapSpot(spot: TapSpot): Modifier = onPlaced { spot.place = it }.pointerInput(spot) {
    awaitEachGesture { spot.finger = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
}
