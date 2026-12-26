package dev.plattnericus.pokyh.core.calm

import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

/**
 * False while a page slides in, then true for good, also when one comes back to it: for what lies below
 * the first screen. The page then opens with what is seen of it, and the rest is there before anyone
 * scrolls. [now]: it is needed at once.
 */
@Composable
fun rememberArrived(now: Boolean = false): Boolean {
    var arrived by rememberSaveable { mutableStateOf(now) }
    LaunchedEffect(Unit) {
        if (arrived) return@LaunchedEffect
        // The slide itself begins a frame after the page is there.
        withFrameNanos {}
        withFrameNanos {}
        Calm.await()
        arrived = true
    }
    return arrived || now
}

/** While [moving] says so, nothing new comes onto the screen ([Calm]). Asked outside of composing: a motion that begins draws nothing anew. */
@Composable
fun HoldCalm(moving: () -> Boolean) {
    val asked by rememberUpdatedState(moving)
    LaunchedEffect(Unit) {
        var holds = false
        try {
            snapshotFlow { asked() }.collect { now ->
                if (now == holds) return@collect
                holds = now
                if (now) Calm.began() else Calm.ended()
            }
        } finally {
            if (holds) Calm.ended()
        }
    }
}
