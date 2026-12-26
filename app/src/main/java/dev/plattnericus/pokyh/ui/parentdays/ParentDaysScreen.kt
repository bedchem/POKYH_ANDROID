@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.parentdays

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.fadeIn
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ParentDaysViewModel @Inject constructor(
    private val appState: AppState,
    private val store: ParentDaysStore,
) : ViewModel() {
    val state: StateFlow<ParentDaysStore.State> = store.state

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        viewModelScope.launch { store.load() }
        viewModelScope.launch { appState.connected.collect { store.load(force = true) } }
    }

    fun retry() {
        viewModelScope.launch { store.load(force = true) }
    }

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                appState.reconnect()
                store.load(force = true)
            } finally {
                _refreshing.value = false
            }
        }
    }
}

/** The parent-teacher days ("Sprechtage") of the school that are coming up. */
@Composable
fun ParentDaysScreen(onNavigateBack: () -> Unit, viewModel: ParentDaysViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    ParentDaysPage(state, refreshing, onNavigateBack, viewModel::refresh, viewModel::retry)
}

@Composable
internal fun ParentDaysPage(state: ParentDaysStore.State, refreshing: Boolean, onNavigateBack: () -> Unit, onRefresh: () -> Unit, onRetry: () -> Unit) {
    val t = strings().parentDays
    PokyhPage(
        topBar = {
            PokyhTopBar(
                title = t.title,
                eyebrow = state.days.size.takeIf { it > 0 }?.let(t.coming),
                nav = TopBarNav.Back(onNavigateBack),
            )
        },
    ) { innerPadding ->
        PokyhPullRefresh(refreshing, onRefresh, Modifier.padding(innerPadding)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 560.dp
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH, top = PokyhSpacing.sm, bottom = PokyhSpacing.xxxl),
                    verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
                ) {
                    when {
                        state.days.isNotEmpty() -> itemsIndexed(state.days, key = { i, d -> "$i ${d.day.id} ${d.day.title}" }) { i, d ->
                            ParentDayCard(d, wide, Modifier.fadeIn(20 + 40 * i.coerceAtMost(5)))
                        }
                        state.known -> item(key = "empty") { EmptyStateView(title = t.emptyTitle, sprite = PixelSprite.Empty, subtitle = t.emptyText) }
                        state.failed -> item(key = "error") { ErrorStateView(message = t.failed, onRetry = onRetry) }
                        else -> item(key = "loading") { CardSkeleton() }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardSkeleton() {
    PokyhCard {
        SkeletonBlock(height = 24.dp, width = 230.dp)
        repeat(2) {
            Spacer(Modifier.height(PokyhSpacing.lg))
            Row(Modifier.fillMaxWidth()) { SkeletonBlock(height = 18.dp, width = if (it == 0) 210.dp else 180.dp) }
        }
    }
}
