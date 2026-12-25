package dev.plattnericus.pokyh.ui.stage

import dev.plattnericus.pokyh.ui.theme.PokyhRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.clean.Leave
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.clean.at
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Whether the stage has to work for this: an answer within [patience] changes nothing on the screen, a
 * longer one takes the sheet away and the mascot waits there, at work if it takes a while. Goes back when it
 * failed; when it worked, the app takes over ([StageOpening]). With reduced motion the sheet stays
 * and its button says that it loads.
 */
@Composable
internal fun stageWorks(stage: Stage, busy: Boolean, failed: Boolean, patience: Long = 300): Boolean {
    var working by remember { mutableStateOf(stage.worksAt >= 0) }
    LaunchedEffect(busy) {
        if (stage.still) return@LaunchedEffect
        if (busy) {
            if (!working) delay(patience)
            working = true
            stage.work()
        } else if (working) {
            // It says it is done a moment before the app is there.
            if (!failed) delay(400)
            working = false
            stage.rest()
        }
    }
    return working
}

/** While the app is open but busy with all of itself (another account): the stage comes over it. */
@Composable
internal fun StageWorking(stage: Stage, status: String, register: Boolean) {
    LaunchedEffect(Unit) {
        stage.reset()
        stage.work()
        // No sheet here: where the last one stood no longer counts.
        stage.sheetTop = stage.height
    }
    StageRoom(stage, Modifier.clickable(interactionSource = null, indication = null) {}) { WorkWords(stage, status, register) }
}

/** How the app opens. */
internal enum class Opening {
    /** For the first time, or as another one: the mascot shows a thumb and says hello. */
    SignedIn,
    /** Unlocked: it leaps to the middle, shows a thumb and is off. */
    Unlocked,
    /** Started again and still unlocked: the same, but where the logo is. */
    Again,
}

/**
 * The app opens: the stage's last scene. The mascot shows a thumb, and after
 * signing in it says hello by [name]. Then the stage opens from where it stands.
 *
 * [onStanding]: now the app may be built. That takes a moment, on slow phones a long one, and must not
 * fall into a leap or swallow the thumb: it does while the mascot stands still.
 *
 * Not with reduced motion: there the app is simply open (PokyhApp).
 */
@Composable
internal fun StageOpening(stage: Stage, how: Opening, name: String?, onStanding: () -> Unit, onDone: () -> Unit) {
    val long = how == Opening.SignedIn
    val t = strings().login
    val haptics = rememberHaptics()
    val standing by rememberUpdatedState(onStanding)
    val done by rememberUpdatedState(onDone)
    /** How far the stage is open, 0…1: on its own clock, so it is seen however busy the app is. */
    var hole by remember { mutableFloatStateOf(0f) }
    val fall = remember { Animatable(0f) }
    var hello by remember { mutableStateOf("") }
    // The sheet as it was a moment ago, empty now: also one that is still on its way out, after a quick answer.
    val sheet = remember { stage.sheetTop.takeIf { stage.panel == null && stage.seat != Seat.Logo && it < stage.height } }
    LaunchedEffect(Unit) {
        launch { fall.animateTo(1f, tween(340, easing = { Leave.at(it) })) }
        val fresh = stage.worksAt < 0
        if (long) stage.work()
        stage.say = null
        stage.film.gazeFree()
        if (how == Opening.Again) {
            stage.wake()
        } else {
            // Out from behind the field first, whatever it was doing there.
            if (fresh && !long) {
                stage.sit(Seat.Floor)
                stage.feel(Moods.calm)
            }
            if (fresh) stage.pass(0.58f)
            stage.strained()
        }
        standing()
        built()
        // The thumb and the opening are always there, however quick it was.
        stage.cheer()
        if (how != Opening.Again) haptics.done()
        if (long) hello = if (name.isNullOrBlank()) t.mascotHello else t.mascotHelloName(name)
        stage.pass(if (long) 1.25f else 0.52f)
        hello = ""
        stage.open()
        while (hole < 1f) {
            withFrameNanos {}
            hole = ((stage.seconds() - stage.openedAt) / if (long) 0.62f else 0.42f).coerceIn(0f, 1f)
        }
        done()
        stage.reset()
    }
    val color = stageColor()
    val paper = PokyhTheme.colors.surface
    StageRoom(
        stage,
        // Nothing of the app is touched before it is seen.
        modifier = if (stage.openedAt < 0) Modifier.clickable(interactionSource = null, indication = null) {} else Modifier,
        ground = false,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val at = stage.where(stage.now())
            val center = Offset(at?.x ?: center.x, at?.let { it.groundY - 14 * it.unit } ?: center.y)
            val wide = FastOutSlowInEasing.transform(hole)
            if (wide <= 0f) {
                drawRect(color)
            } else {
                val far = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
                val r = far * wide
                // A lighter rim runs ahead of the opening.
                drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addOval(Rect(center, r)) }, color)
                drawCircle(Brand.accent.copy(alpha = 0.28f * (1 - wide)), radius = r + 9.dp.toPx(), center = center, style = Stroke(18.dp.toPx()))
            }
            if (sheet != null && fall.value < 1f) {
                val y = sheet + (size.height - sheet) * fall.value
                drawRoundRect(paper, Offset(0f, y), Size(size.width, size.height - y + 40.dp.toPx()), CornerRadius(PokyhRadius.sheet.toPx()))
            }
        }
        if (long) StageWords(stage, hello, "", large = true)
    }
}

/** Until the app's first page is built, a second at most: the frames that takes are long ones. */
private suspend fun built() {
    val began = withFrameNanos { it }
    var last = began
    var quick = 0
    while (quick < 3 && last - began < 1_000_000_000L) {
        val now = withFrameNanos { it }
        quick = if (now - last < Stage.LONGEST_FRAME) quick + 1 else 0
        last = now
    }
}
