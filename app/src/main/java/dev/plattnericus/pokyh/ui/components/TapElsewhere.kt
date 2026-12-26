package dev.plattnericus.pokyh.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced

/** Every tap in the window, told to those with something picked. */
internal class Taps {
    private val waiting = mutableListOf<(Offset) -> Unit>()

    /** The box around the whole window: where a tap was, and where a chart is, are told apart in its window. */
    var place: LayoutCoordinates? = null

    fun add(heard: (Offset) -> Unit) { waiting += heard }
    fun remove(heard: (Offset) -> Unit) { waiting -= heard }

    fun tapped(at: Offset) {
        val inWindow = place?.takeIf { it.isAttached }?.localToWindow(at) ?: return
        // One that lets go takes itself off the list.
        waiting.toList().forEach { it(inWindow) }
    }
}

private val LocalTaps = staticCompositionLocalOf<Taps?> { null }

/** Goes around the whole app and hears its taps, without taking any of them away. A finger that scrolls is none. */
@Composable
fun TapHost(content: @Composable () -> Unit) {
    val taps = remember { Taps() }
    CompositionLocalProvider(LocalTaps provides taps) {
        Box(
            Modifier.onPlaced { taps.place = it }.pointerInput(taps) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (waitForUpOrCancellation(PointerEventPass.Initial) != null) taps.tapped(down.position)
                }
            },
            propagateMinConstraints = true,
        ) { content() }
    }
}

/** For a chart that has something [picked]: a tap anywhere but on it calls [letGo]. Taps on it stay its own. */
@Composable
fun Modifier.onTapElsewhere(picked: Boolean, letGo: () -> Unit): Modifier {
    val taps = LocalTaps.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val current by rememberUpdatedState(letGo)
    if (picked && taps != null) {
        DisposableEffect(taps) {
            val heard = { at: Offset ->
                val onIt = place[0]?.takeIf { it.isAttached }?.boundsInWindow()?.contains(at) == true
                if (!onIt) current()
            }
            taps.add(heard)
            onDispose { taps.remove(heard) }
        }
    }
    return onPlaced { place[0] = it }
}
