package dev.plattnericus.pokyh.ui.theme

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
import androidx.compose.ui.graphics.ImageBitmap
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** As long as on the website (ThemeProvider.toggleWithRipple). */
private const val REVEAL_MS = 700

/** While a [ThemeReveal] plays the colours change at once: the circle shows the new ones, finished. */
internal var themeChangesAtOnce by mutableStateOf(false)
    private set

val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealState?> { null }

/**
 * The website's light/dark change: the new colours grow as a circle from the spot that was
 * tapped. A picture of the window as it was lies on top and the circle opens in it, so the whole
 * screen changes in one move, however much is on it.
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
    val dark = PokyhTheme.colors.isDark
    LaunchedEffect(view, dark) {
        window()?.let {
            WindowCompat.getInsetsController(it, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalThemeReveal provides reveal) {
        Box(Modifier.onGloballyPositioned { reveal.origin = it.positionInWindow() }, propagateMinConstraints = true) {
            content()
            reveal.before?.let { before ->
                val hole = remember { Path() }
                Canvas(Modifier.matchParentSize()) {
                    val centre = reveal.centre - reveal.origin
                    val far = hypot(maxOf(centre.x, size.width - centre.x), maxOf(centre.y, size.height - centre.y))
                    hole.rewind()
                    hole.addOval(Rect(centre, far * reveal.progress.value))
                    clipPath(hole, ClipOp.Difference) { drawImage(before, topLeft = -reveal.origin) }
                }
            }
        }
    }
}

@Stable
class ThemeRevealState internal constructor(private val scope: CoroutineScope, private val window: () -> Window?) {
    /** The window as it looked before, only while the circle grows. */
    internal var before by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var centre = Offset.Zero
        private set
    internal var origin = Offset.Zero
    internal val progress = Animatable(0f)
    private var running: Job? = null

    /** Plays [change], a new theme, as a circle from [from] (in the window). */
    fun play(from: Offset, change: () -> Unit) {
        val last = running
        running = scope.launch {
            // Tapped again on the way: the picture then holds the half-grown circle.
            val picture = window()?.let { photograph(it) }
            last?.cancelAndJoin()
            if (picture == null) {
                change()
                return@launch
            }
            try {
                progress.snapTo(0f)
                centre = from
                before = picture
                themeChangesAtOnce = true
                // First the picture is up, then everything under it changes, then the circle opens.
                withFrameNanos {}
                change()
                repeat(3) { withFrameNanos {} }
                progress.animateTo(1f, tween(REVEAL_MS, easing = EaseOutCubic))
            } finally {
                before = null
                themeChangesAtOnce = false
            }
        }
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

private tailrec fun Context.activity(): Activity? = when (this) {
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
