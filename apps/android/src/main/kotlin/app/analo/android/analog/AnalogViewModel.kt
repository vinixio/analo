package app.analo.android.analog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.android.data.AnalogPrefs
import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.AnalogState
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ProfileRole
import app.analo.providers.ImportFailureReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Destination { Live, Menu, Settings }

enum class PlaybackStatus { Idle, Loading, Playing, Error }

data class AnalogUiState(
    val analog: AnalogState,
    val destination: Destination = Destination.Live,
    val infoVisible: Boolean = false,
    /** Incremented on every overlay trigger so the dismissal timer restarts (INTERACTION.md 2). */
    val infoRevision: Int = 0,
    val playback: PlaybackStatus = PlaybackStatus.Idle,
    val catalogLoading: Boolean = true,
    val catalogError: ImportFailureReason? = null,
    val hasSource: Boolean = false,
    val isAdministrator: Boolean = false,
    val catalogRevision: Int = 0,
)

class AnalogViewModel(private val container: AppContainer) : ViewModel() {
    private val profile = container.activeProfile
    private val _state = MutableStateFlow(
        AnalogUiState(AnalogState.initial(emptyList()), isAdministrator = profile.role == ProfileRole.Administrator),
    )
    val state: StateFlow<AnalogUiState> = _state
    private var restoredRevision = -1

    init {
        viewModelScope.launch {
            container.catalog.snapshot.collect { snap ->
                // Authorization applies before anything reaches navigation, UI or the player.
                val visible = Authorization.filter(profile, container.policy, snap.catalog.categories)
                _state.update { s ->
                    var analog = s.analog.copy(categories = visible).normalized()
                    if (snap.revision != restoredRevision && !snap.loading) {
                        restoredRevision = snap.revision
                        val saved = container.analogPrefs.load(profile.id)
                        analog = analog.restored(saved.category, saved.channel, saved.byCategory)
                    }
                    s.copy(
                        analog = analog,
                        catalogLoading = snap.loading,
                        catalogError = snap.error,
                        hasSource = snap.hasSource,
                        catalogRevision = snap.revision,
                    )
                }
            }
        }
    }

    fun onAction(action: AnalogAction) = _state.update { s ->
        if (s.destination != Destination.Live) return@update s
        val next = s.analog.reduce(action)
        if (next == s.analog) s
        else s.copy(analog = next, infoVisible = true, infoRevision = s.infoRevision + 1, playback = PlaybackStatus.Loading)
    }

    fun toggleInfo() = _state.update { s ->
        if (s.destination != Destination.Live || s.analog.currentChannel == null) s
        else s.copy(infoVisible = !s.infoVisible, infoRevision = s.infoRevision + 1)
    }

    fun hideInfo(revision: Int) = _state.update { s ->
        if (s.infoRevision == revision) s.copy(infoVisible = false) else s
    }

    fun back() = _state.update { s ->
        when (s.destination) {
            Destination.Live -> s.copy(destination = Destination.Menu, infoVisible = false)
            Destination.Menu -> s.copy(destination = Destination.Live)
            Destination.Settings -> s.copy(destination = Destination.Menu)
        }
    }

    fun goLive() = _state.update { it.copy(destination = Destination.Live) }

    fun openSettings() = _state.update {
        if (it.isAdministrator) it.copy(destination = Destination.Settings) else it
    }

    /**
     * Resolves the stream locator right before playback, re-checking authorization
     * (ARCHITECTURE.md section 7). Returns null for anything the profile may not play.
     */
    fun playbackUrl(id: ContentId?): String? {
        if (id == null || !Authorization.canAccess(profile, container.policy, id)) return null
        return container.catalog.locatorFor(id)
    }

    fun onPlaybackStatus(status: PlaybackStatus, id: ContentId?) {
        _state.update { it.copy(playback = status) }
        // Only a channel that actually played becomes the remembered one.
        if (status == PlaybackStatus.Playing && id != null) {
            val a = _state.value.analog
            if (a.channelId == id) {
                container.analogPrefs.save(profile.id, AnalogPrefs.Saved(a.categoryId, a.channelId, a.lastChannelByCategory))
            }
        }
    }
}
