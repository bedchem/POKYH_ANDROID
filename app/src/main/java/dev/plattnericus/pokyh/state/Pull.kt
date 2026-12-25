package dev.plattnericus.pokyh.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What pulling a page down does ([dev.plattnericus.pokyh.ui.components.PokyhPullRefresh]): it is [read] again, after
 * whatever the sign-in still lacks ([AppState.reconnect]). What is on screen stays meanwhile.
 */
class Pull(private val scope: CoroutineScope, private val appState: AppState, private val read: suspend () -> Unit) {
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun down() {
        if (_refreshing.value) return
        _refreshing.value = true
        scope.launch {
            try {
                appState.reconnect()
                read()
            } finally {
                _refreshing.value = false
            }
        }
    }
}
