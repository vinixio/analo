package app.analo.android.analog

import androidx.lifecycle.ViewModel
import app.analo.android.CatalogProvider
import app.analo.android.defaultCatalogProvider
import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.AnalogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class AnalogUiState(
    val analog: AnalogState,
    val infoVisible: Boolean = false,
    /** Incremented on every overlay trigger so the dismissal timer restarts (INTERACTION.md 2). */
    val infoRevision: Int = 0,
    val menuOpen: Boolean = false,
)

class AnalogViewModel(catalog: CatalogProvider = defaultCatalogProvider()) : ViewModel() {
    private val _state = MutableStateFlow(AnalogUiState(AnalogState.initial(catalog.categories())))
    val state: StateFlow<AnalogUiState> = _state

    fun onAction(action: AnalogAction) = _state.update { s ->
        if (s.menuOpen) return@update s
        val next = s.analog.reduce(action)
        if (next == s.analog) s else s.copy(analog = next, infoVisible = true, infoRevision = s.infoRevision + 1)
    }

    fun toggleInfo() = _state.update { s ->
        if (s.menuOpen || s.analog.currentChannel == null) s
        else s.copy(infoVisible = !s.infoVisible, infoRevision = s.infoRevision + 1)
    }

    fun hideInfo(revision: Int) = _state.update { s ->
        if (s.infoRevision == revision) s.copy(infoVisible = false) else s
    }

    fun openMenu() = _state.update { it.copy(menuOpen = true, infoVisible = false) }

    fun closeMenu() = _state.update { it.copy(menuOpen = false) }
}
