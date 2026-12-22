package app.analo.android.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.android.data.CatalogRepository
import app.analo.domain.source.Redaction
import app.analo.domain.source.SourceConfig
import app.analo.domain.source.SourceIssue
import app.analo.domain.source.SourceValidator
import app.analo.providers.ImportFailureReason
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SourceType { M3u, Xtream }

sealed interface SaveStatus {
    data object Idle : SaveStatus
    data object Working : SaveStatus
    data class Success(val channels: Int) : SaveStatus
    data class Invalid(val issues: List<SourceIssue>) : SaveStatus
    data class Failed(val reason: ImportFailureReason) : SaveStatus
}

/** Form state deliberately has no password in toString-able diagnostics beyond the data class below. */
data class SettingsUiState(
    val type: SourceType = SourceType.M3u,
    val m3uUrl: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val status: SaveStatus = SaveStatus.Idle,
    /** Redacted description of the saved source, e.g. "https://host:8080". Never a secret. */
    val currentEndpoint: String? = null,
    val currentType: SourceType? = null,
    /** Optional XMLTV guide URL typed by the user. May carry credentials, so it is kept out of toString. */
    val epgUrl: String = "",
    val epgInvalid: Boolean = false,
) {
    override fun toString() = "SettingsUiState(type=$type, status=$status)"
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.catalog
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state
    private var job: Job? = null

    val epgStatus: StateFlow<app.analo.android.data.EpgStatus> = container.epgSync.status

    init {
        reloadCurrent()
        _state.update { it.copy(epgUrl = container.epgSync.customUrl.orEmpty()) }
        container.epgSync.refreshStatus()
    }

    fun setEpgUrl(v: String) = _state.update { it.copy(epgUrl = v, epgInvalid = false) }

    /** Saves the optional guide URL (blank returns to the one derived from the source) and downloads it now. */
    fun saveEpg() {
        val url = _state.value.epgUrl.trim()
        if (url.isNotEmpty() && !app.analo.providers.XmltvLoader.isValidUrl(url)) { _state.update { it.copy(epgInvalid = true) }; return }
        container.epgSync.setCustomUrl(url)
        refreshEpg()
    }

    fun refreshEpg() { container.scope.launch { container.epgSync.refresh(force = true) } }

    private fun reloadCurrent() {
        val saved = repo.savedSource
        _state.update {
            it.copy(
                currentEndpoint = when (saved) {
                    is SourceConfig.M3uPlaylist -> Redaction.endpoint(saved.url)
                    is SourceConfig.XtreamCodes -> Redaction.endpoint(saved.server)
                    null -> null
                },
                currentType = when (saved) {
                    is SourceConfig.M3uPlaylist -> SourceType.M3u
                    is SourceConfig.XtreamCodes -> SourceType.Xtream
                    null -> null
                },
            )
        }
    }

    val longPress = container.remotePrefs.longPress
    fun setLongPress(v: app.analo.domain.analog.RemoteLongPress) = container.remotePrefs.setLongPress(v)

    fun setType(t: SourceType) = _state.update { it.copy(type = t, status = SaveStatus.Idle) }
    fun setM3uUrl(v: String) = _state.update { it.copy(m3uUrl = v, status = SaveStatus.Idle) }
    fun setServer(v: String) = _state.update { it.copy(server = v, status = SaveStatus.Idle) }
    fun setUsername(v: String) = _state.update { it.copy(username = v, status = SaveStatus.Idle) }
    fun setPassword(v: String) = _state.update { it.copy(password = v, status = SaveStatus.Idle) }

    fun save() {
        if (_state.value.status == SaveStatus.Working) return // ignore repeated presses while loading
        val s = _state.value
        val config = when (s.type) {
            SourceType.M3u -> SourceConfig.M3uPlaylist(s.m3uUrl.trim())
            SourceType.Xtream -> SourceConfig.XtreamCodes(s.server.trim(), s.username.trim(), s.password)
        }
        val issues = SourceValidator.validate(config)
        if (issues.isNotEmpty()) {
            _state.update { it.copy(status = SaveStatus.Invalid(issues)) }
            return
        }
        job?.cancel()
        _state.update { it.copy(status = SaveStatus.Working) }
        job = viewModelScope.launch {
            repo.trySetSource(config)
                .onSuccess { n ->
                    // Clear secrets from the form once stored.
                    _state.update { it.copy(status = SaveStatus.Success(n), m3uUrl = "", password = "", username = "", server = "") }
                    reloadCurrent()
                }
                .onFailure { e -> _state.update { it.copy(status = SaveStatus.Failed(CatalogRepository.reasonOf(e))) } }
        }
    }

    fun remove() {
        job?.cancel()
        job = viewModelScope.launch {
            repo.removeSource()
            _state.update { it.copy(status = SaveStatus.Idle) }
            reloadCurrent()
        }
    }
}
