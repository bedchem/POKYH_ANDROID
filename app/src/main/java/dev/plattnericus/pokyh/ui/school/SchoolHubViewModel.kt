package dev.plattnericus.pokyh.ui.school

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.navigation.AppTab
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * SchoolHubView.swift, ported. No network calls of its own — just the `isParent` flag that hides
 * the "Erinnerungen" row (parent accounts have no class reminders) and the tab-switch for "Noten".
 */
@HiltViewModel
class SchoolHubViewModel @Inject constructor(
    private val appState: AppState,
    private val bellStore: dev.plattnericus.pokyh.core.bell.BellStore,
) : ViewModel() {

    /** The numbers on the tiles, from the bell's copy of the to-dos and reminders. */
    val waiting: StateFlow<dev.plattnericus.pokyh.core.bell.BellStore.Waiting> = bellStore.waiting

    fun onShown() = bellStore.recount()

    data class UiState(
        val isParent: Boolean = false,
        val hasUntis: Boolean = true,
        /** An account of the Digitales Register: its own places instead of WebUntis' class register. */
        val isRegister: Boolean = false,
        /** "4BFS · LBS Brixen", as the web's hub subtitle. */
        val subtitle: String = "",
    )

    private val _state = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            appState.session.collect { s ->
                _state.update {
                    it.copy(
                        isParent = s?.isParent ?: false,
                        hasUntis = s?.hasUntis != false,
                        isRegister = s?.isRegister == true,
                        subtitle = listOfNotNull(
                            s?.klasseName?.takeIf { n -> n.isNotBlank() },
                            s?.schoolRef?.let { r -> r.name.ifEmpty { r.loginName } },
                        ).joinToString(" · "),
                    )
                }
            }
        }
    }

    /** "Noten" row — switches the bottom tab instead of pushing a route (HomeViewModel does the same). */
    fun selectGradesTab() = appState.selectTab(AppTab.Grades)
}
