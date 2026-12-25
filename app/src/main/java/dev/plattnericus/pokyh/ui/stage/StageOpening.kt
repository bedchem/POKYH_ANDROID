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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.clean.Leave
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.clean.at
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Whether the stage has to work for this: an answer within [patience] changes nothing on the screen, a
 * longer one takes the sheet away and the mascot works there. Goes back when it
 * failed; when it worked, the app takes over ([StageOpening]).
 */
@Composable
internal fun stageWorks(stage: Stage, busy: Boolean, failed: Boolean, patience: Long = 300): Boolean {
    var working by remember { mutableStateOf(stage.worksAt >= 0) }
    LaunchedEffect(busy) {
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
    }
    StageRoom(stage, Modifier.clickable(interactionSource = null, indication = null) {}) { WorkWords(stage, status, register) }
}

/** How the app opens. */
internal enum class Opening {
    /** For the first time, or as another one: the mascot shows a thumb and says hello. */
    SignedIn,
    /** Unlocked: it leaps to the middle and is off. */
    Unlocked,
    /** Started again and still unlocked: straight from the logo. */
    Again,
}

/**
 * The app opens: the stage's last scene. The mascot shows a thumb, and after
 * signing in it says hello by [name]. Then the stage opens from where it stands.
 *
 * [onStanding]: now the app may be built. That takes a moment, on slow phones a long one, and must not
 * fall into a leap: it does while the mascot stands still.
 */
@Composable
internal fun StageOpening(stage: Stage, how: Opening, name: String?, onStanding: () -> Unit, onDone: () -> Unit) {
    val long = how == Opening.SignedIn
    val t = strings().login
    val still = rememberReducedMotion()
    val haptics = rememberHaptics()
    val standing by rememberUpdatedState(onStanding)
    val done by rememberUpdatedState(onDone)
    val hole = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    var hello by remember { mutableStateOf("") }
    // The sheet as it was a moment ago, empty now.
    val sheet = remember { if (stage.worksAt >= 0 || stage.panel != null || stage.seat == Seat.Logo) null else stage.sheetTop }
    LaunchedEffect(Unit) {
        launch { fall.animateTo(1f, tween(340, easing = { Leave.at(it) })) }
        val fresh = stage.worksAt < 0
        if (long) stage.work()
        stage.say = null
        stage.film.gazeFree()
        if (how == Opening.Again) {
            stage.wake(still)
        } else {
            // Out from behind the field first, whatever it was doing there.
            if (fresh && !long) {
                stage.sit(Seat.Floor)
                stage.feel(Moods.calm)
            }
            if (!still && fresh) delay(580)
        }
        standing()
        repeat(2) { withFrameNanos {} }
        if (how != Opening.Again) {
            stage.cheer()
            haptics.done()
            if (long) hello = if (name.isNullOrBlank()) t.mascotHello else t.mascotHelloName(name)
            delay(if (long) 1250 else 520)
        }
        hello = ""
        stage.open()
        hole.animateTo(1f, tween(if (still) 240 else if (long) 620 else 420, easing = FastOutSlowInEasing))
        done()
        stage.reset()
    }
    val color = stageColor()
    val paper = PokyhTheme.colors.surface
    StageRoom(
        stage,
        // Nothing of the app is touched before it is seen.
        modifier = if (hole.value == 0f) Modifier.clickable(interactionSource = null, indication = null) {} else Modifier,
        ground = false,
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { if (still) alpha = 1 - hole.value }) {
            val at = stage.where(stage.seconds(stage.frame))
            val center = Offset(at?.x ?: center.x, at?.let { it.groundY - 14 * it.unit } ?: center.y)
            if (hole.value <= 0f || still) {
                drawRect(color)
            } else {
                val far = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
                val r = far * hole.value
                // A lighter rim runs ahead of the opening.
                drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addOval(Rect(center, r)) }, color)
                drawCircle(Brand.accent.copy(alpha = 0.28f * (1 - hole.value)), radius = r + 9.dp.toPx(), center = center, style = Stroke(18.dp.toPx()))
            }
            if (sheet != null && fall.value < 1f) {
                val y = sheet + (size.height - sheet) * fall.value
                drawRoundRect(paper, Offset(0f, y), Size(size.width, size.height - y + 40.dp.toPx()), CornerRadius(PokyhRadius.sheet.toPx()))
            }
        }
        if (long) StageWords(stage, hello, "", large = true)
    }
}

