package dev.plattnericus.pokyh.ui.school

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which places the School tab has for this account, and how much is waiting in them. */
@HiltViewModel
class SchoolHubViewModel @Inject constructor(
    private val appState: AppState,
    private val bellStore: dev.plattnericus.pokyh.core.bell.BellStore,
    private val parentDaysStore: dev.plattnericus.pokyh.core.parentdays.ParentDaysStore,
) : ViewModel() {

    /** The parent-teacher days coming up; their tile is there only while there is one. */
    val parentDays: StateFlow<dev.plattnericus.pokyh.core.parentdays.ParentDaysStore.State> = parentDaysStore.state

    /** The numbers on the tiles, from the bell's copy of the to-dos and reminders. */
    val waiting: StateFlow<dev.plattnericus.pokyh.core.bell.BellStore.Waiting> = bellStore.waiting

    fun onShown() {
        bellStore.recount()
        viewModelScope.launch { parentDaysStore.load() }
    }

    data class UiState(
        val isParent: Boolean = false,
        val hasUntis: Boolean = true,
        /** An account of the Digitales Register: its own places instead of WebUntis' class register. */
        val isRegister: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            appState.session.collect { s ->
                _state.update {
                    it.copy(isParent = s?.isParent ?: false, hasUntis = s?.hasUntis != false, isRegister = s?.isRegister == true)
                }
            }
        }
    }
}
