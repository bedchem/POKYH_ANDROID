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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Shorter than this the spinner only flickers, and an answer from the cache looks like nothing happened. */
private const val MIN_SPIN_MS = 500L

/**
 * Pull down to read the page again, the same everywhere. What is on screen stays while it loads.
 *
 * The spinner is held here rather than bound to [refreshing] directly: Material only puts it away
 * when the flag goes from true to false, so a refresh that ends at once would leave it hanging.
 */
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
    var spinning by remember { mutableStateOf(false) }
    LaunchedEffect(spinning) {
        if (!spinning) return@LaunchedEffect
        delay(MIN_SPIN_MS)
        snapshotFlow { running }.first { !it }
        spinning = false
    }
    Box(
        modifier
            .fillMaxSize()
            .pullToRefresh(isRefreshing = spinning, state = state, enabled = enabled) {
                spinning = true
                onRefresh()
            },
    ) {
        content()
        PullToRefreshDefaults.Indicator(
            state = state,
            isRefreshing = spinning,
            modifier = Modifier.align(Alignment.TopCenter),
            containerColor = PokyhTheme.colors.card,
            color = Brand.accent,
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
