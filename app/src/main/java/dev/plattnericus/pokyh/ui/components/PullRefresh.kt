@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import dev.plattnericus.pokyh.data.network.SharedAnswers
import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Shorter than this nobody sees that anything happened, and an answer from the cache looks like nothing. */
private const val MIN_WORK_MS = 600L

/** Pull down to read the page again, the same everywhere. What is on the page stays meanwhile. */
@Composable
fun PokyhPullRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val running by rememberUpdatedState(refreshing)
    var working by remember { mutableStateOf(false) }
    var storedBefore by remember { mutableIntStateOf(0) }
    LaunchedEffect(working) {
        if (!working) return@LaunchedEffect
        delay(MIN_WORK_MS)
        snapshotFlow { running }.first { !it }
        working = false
        Feedback.refreshed(storedBefore)
    }
    // Felt where it can be let go.
    val haptics = rememberHaptics()
    val ready by remember { derivedStateOf { state.distanceFraction >= 1f } }
    LaunchedEffect(ready) { if (ready && !working) haptics.picked() }
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .pullToRefresh(isRefreshing = working, state = state, enabled = enabled) {
                working = true
                storedBefore = Feedback.standInCopies
                // Asked for by hand: nothing read a moment ago answers it.
                SharedAnswers.forget()
                onRefresh()
            },
    ) {
        content()
        PullToRefreshDefaults.Indicator(
            state = state,
            isRefreshing = working,
            containerColor = PokyhTheme.colors.menu,
            color = PokyhTheme.colors.accentText,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/** A placeholder that fades away over the content arriving under it, instead of being swapped for it. */
@Composable
fun LoadingFade(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = EnterTransition.None,
        exit = fadeOut(tween(PokyhMotion.durationStandard)),
    ) { content() }
}
