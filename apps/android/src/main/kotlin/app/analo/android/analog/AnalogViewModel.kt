package app.analo.android.analog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.android.data.AnalogPrefs
import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.AnalogState
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Movie
import app.analo.domain.catalog.MovieCategory
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.profile.PlaybackCheck
import app.analo.domain.profile.PlaybackGuard
import app.analo.domain.profile.PolicyEditor
import app.analo.domain.review.ReviewQueue
import app.analo.domain.profile.filterMovies
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.security.PinPolicy
import app.analo.domain.security.PinResult
import app.analo.providers.ImportFailureReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Destination { Live, Menu, Settings, Profiles, Movies, Detail, Vod, Parental }

/** A Continue Watching card: the movie plus its saved progress. */
data class ContinueItem(val movie: Movie, val progress: PlaybackProgress)

data class MovieDetail(val movie: Movie, val progress: PlaybackProgress?)

/** What the VOD player was asked to open. [startMs] is already clamped by the resume policy. */
data class VodRequest(val movie: Movie, val startMs: Long, val preferences: MediaPreferences)

enum class PlaybackStatus { Idle, Loading, Playing, Error }

/** What a successful PIN entry unlocks. */
sealed interface PinPurpose {
    data object OpenSettings : PinPurpose
    data object ManageProfiles : PinPurpose
    data object OpenParental : PinPurpose
    data object ChangePin : PinPurpose
    data class SwitchProfile(val id: ProfileId) : PinPurpose
}

enum class PinStep { Verify, EnterNew, ConfirmNew }
enum class PinError { Wrong, Locked, InvalidFormat, Mismatch }

/** UI-visible state of the PIN dialog. Digits being typed live in the dialog, never here. */
data class PinPrompt(
    val purpose: PinPurpose,
    val step: PinStep,
    val error: PinError? = null,
    val attemptsLeft: Int = 0,
    val lockedSeconds: Long = 0,
)

data class AnalogUiState(
    val analog: AnalogState,
    val profile: Profile,
    val profiles: List<Profile> = emptyList(),
    val destination: Destination = Destination.Live,
    val infoVisible: Boolean = false,
    /** Incremented on every overlay trigger so the dismissal timer restarts (INTERACTION.md 2). */
    val infoRevision: Int = 0,
    val playback: PlaybackStatus = PlaybackStatus.Idle,
    val catalogLoading: Boolean = true,
    val catalogError: ImportFailureReason? = null,
    val hasSource: Boolean = false,
    val catalogRevision: Int = 0,
    val pinSet: Boolean = false,
    val canManageProfiles: Boolean = false,
    val pinPrompt: PinPrompt? = null,
    val movies: List<MovieCategory> = emptyList(),
    val continueItems: List<ContinueItem> = emptyList(),
    val detail: MovieDetail? = null,
    val vod: VodRequest? = null,
    val policies: Map<ProfileId, app.analo.domain.profile.ParentalPolicy> = emptyMap(),
    /** Catalog ids the administrator has not decided on yet (review queue). */
    val pendingReview: List<ContentId> = emptyList(),
) {
    val isAdministrator: Boolean get() = profile.role == ProfileRole.Administrator
}

class AnalogViewModel(private val container: AppContainer) : ViewModel() {
    private val security = container.security
    private val profileRepo = container.profiles
    private val _state = MutableStateFlow(
        AnalogUiState(AnalogState.initial(emptyList()), profileRepo.state.value.active.profile),
    )
    val state: StateFlow<AnalogUiState> = _state
    private var restoredKey: Pair<Int, ProfileId>? = null
    private var firstPinEntry: String? = null

    init {
        viewModelScope.launch {
            // Re-evaluated whenever the catalog or the active profile changes.
            kotlinx.coroutines.flow.combine(container.catalog.snapshot, profileRepo.state, container.review.reviewed) { c, p, r -> Triple(c, p, r) }
                .collect { (snap, profiles, reviewed) -> apply(snap, profiles, reviewed) }
        }
    }

    private fun apply(
        snap: app.analo.android.data.CatalogSnapshot,
        profiles: app.analo.android.data.ProfilesState,
        reviewed: Set<ContentId>,
    ) {
        val entry = profiles.active
        val catalogIds = snap.catalog.categories.flatMap { c -> c.channels.map { it.id } } +
            snap.catalog.movies.flatMap { c -> c.movies.map { it.id } }
        if (!snap.loading) container.review.forgetUnknown(catalogIds)
        val visible = Authorization.filter(entry.profile, entry.policy, snap.catalog.categories)
        val visibleMovies = Authorization.filterMovies(entry.profile, entry.policy, snap.catalog.movies)
        _state.update { s ->
            val switched = s.profile.id != entry.profile.id
            // Live policy recheck: leave a movie page or player the active profile may no longer open.
            fun stops(id: ContentId?) = PlaybackGuard.recheck(entry.profile, entry.policy, id) == PlaybackCheck.Stop
            val vodStopped = s.vod != null && stops(s.vod.movie.id)
            val detailStopped = s.detail != null && s.destination == Destination.Detail && stops(s.detail.movie.id)
            var analog = (if (switched) AnalogState.initial(emptyList()) else s.analog).copy(categories = visible).normalized()
            val key = snap.revision to entry.profile.id
            if (key != restoredKey && !snap.loading) {
                restoredKey = key
                val saved = container.analogPrefs.load(entry.profile.id)
                analog = analog.restored(saved.category, saved.channel, saved.byCategory)
            }
            s.copy(
                analog = analog,
                profile = entry.profile,
                profiles = profiles.profiles,
                movies = visibleMovies,
                policies = profiles.entries.associate { it.profile.id to it.policy },
                pendingReview = ReviewQueue.pending(catalogIds, reviewed),
                // Never keep another profile's cards, details or player request after a switch.
                continueItems = if (switched) emptyList() else s.continueItems,
                detail = if (switched || detailStopped || vodStopped) null else s.detail,
                vod = if (switched || vodStopped) null else s.vod,
                destination = if (vodStopped || detailStopped) Destination.Movies else s.destination,
                playback = if (switched) PlaybackStatus.Idle else s.playback,
                infoVisible = if (switched) false else s.infoVisible,
                catalogLoading = snap.loading,
                catalogError = snap.error,
                hasSource = snap.hasSource,
                catalogRevision = snap.revision,
                pinSet = security.isPinSet,
                canManageProfiles = entry.profile.role == ProfileRole.Administrator && !security.requiresPin(),
            )
        }
    }

    private fun refreshSecurityFlags() = _state.update {
        it.copy(pinSet = security.isPinSet, canManageProfiles = it.isAdministrator && !security.requiresPin())
    }

    // ---- analog navigation -------------------------------------------------------------------

    fun onAction(action: AnalogAction) = _state.update { s ->
        if (s.destination != Destination.Live || s.pinPrompt != null) return@update s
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

    fun back() {
        val s = _state.value
        if (s.pinPrompt != null) { cancelPin(); return }
        when (s.destination) {
            Destination.Vod -> { exitVod(); return }
            Destination.Detail -> { refreshContinue() }
            else -> Unit
        }
        _state.update {
            when (it.destination) {
                Destination.Live -> it.copy(destination = Destination.Menu, infoVisible = false)
                Destination.Menu -> it.copy(destination = Destination.Live)
                Destination.Settings, Destination.Profiles, Destination.Movies, Destination.Parental -> it.copy(destination = Destination.Menu)
                Destination.Detail -> it.copy(destination = Destination.Movies)
                Destination.Vod -> it.copy(destination = Destination.Detail)
            }
        }
    }

    fun goLive() = _state.update { it.copy(destination = Destination.Live) }

    // ---- protected navigation ------------------------------------------------------------------

    fun openSettings() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.OpenSettings, PinStep.Verify) else go(Destination.Settings)
    }

    fun openProfiles() = go(Destination.Profiles)

    /** Admin-only management mode on the profiles screen. */
    fun requestManageProfiles() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.ManageProfiles, PinStep.Verify) else refreshSecurityFlags()
    }

    fun startSetPin() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.ChangePin, PinStep.Verify) else prompt(PinPurpose.ChangePin, PinStep.EnterNew)
    }

    fun switchProfile(id: ProfileId) {
        val target = profileRepo.state.value.profiles.firstOrNull { it.id == id } ?: return
        if (target.id == _state.value.profile.id) { go(Destination.Live); return }
        // Administrator profiles are protected once a PIN exists; others never expose admin rights.
        if (target.role == ProfileRole.Administrator && security.requiresPin()) {
            prompt(PinPurpose.SwitchProfile(id), PinStep.Verify)
        } else completeSwitch(id)
    }

    private fun completeSwitch(id: ProfileId) {
        // Leaving an administrator profile always ends the admin session.
        container.progress.end()
        if (_state.value.isAdministrator) security.lock()
        profileRepo.setActive(id)
        _state.update { it.copy(destination = Destination.Live, pinPrompt = null) }
        refreshSecurityFlags()
    }

    fun createProfile(name: String, role: ProfileRole): Boolean {
        if (!_state.value.canManageProfiles) return false
        security.touch()
        return profileRepo.create(name, role)
    }

    fun deleteProfile(id: ProfileId): Boolean {
        if (!_state.value.canManageProfiles) return false
        security.touch()
        return profileRepo.delete(id)
    }

    private fun go(d: Destination) = _state.update { it.copy(destination = d) }

    private fun prompt(purpose: PinPurpose, step: PinStep) {
        firstPinEntry = null
        _state.update { it.copy(pinPrompt = PinPrompt(purpose, step), infoVisible = false) }
    }

    fun cancelPin() {
        firstPinEntry = null
        _state.update { it.copy(pinPrompt = null) }
    }

    /** Hashing is deliberately expensive, so it runs off the main thread. */
    fun submitPin(pin: String) {
        val prompt = _state.value.pinPrompt ?: return
        viewModelScope.launch {
            when (prompt.step) {
                PinStep.Verify -> {
                    val result = withContext(Dispatchers.Default) { security.verify(pin) }
                    when (result) {
                        PinResult.Success, PinResult.NotSet -> onVerified(prompt.purpose)
                        is PinResult.Wrong -> setPromptError(PinError.Wrong, attempts = result.attemptsBeforeLock)
                        is PinResult.Locked -> setPromptError(PinError.Locked, seconds = (result.remainingMs + 999) / 1000)
                    }
                }
                PinStep.EnterNew ->
                    if (!PinPolicy.isValidFormat(pin)) setPromptError(PinError.InvalidFormat)
                    else {
                        firstPinEntry = pin
                        _state.update { it.copy(pinPrompt = prompt.copy(step = PinStep.ConfirmNew, error = null)) }
                    }
                PinStep.ConfirmNew ->
                    if (pin != firstPinEntry) {
                        firstPinEntry = null
                        _state.update { it.copy(pinPrompt = prompt.copy(step = PinStep.EnterNew, error = PinError.Mismatch)) }
                    } else {
                        withContext(Dispatchers.Default) { security.setPin(pin) }
                        firstPinEntry = null
                        _state.update { it.copy(pinPrompt = null) }
                        refreshSecurityFlags()
                    }
            }
        }
    }

    private fun setPromptError(error: PinError, attempts: Int = 0, seconds: Long = 0) = _state.update {
        it.copy(pinPrompt = it.pinPrompt?.copy(error = error, attemptsLeft = attempts, lockedSeconds = seconds))
    }

    private fun onVerified(purpose: PinPurpose) {
        when (purpose) {
            PinPurpose.OpenSettings -> _state.update { it.copy(pinPrompt = null, destination = Destination.Settings) }
            PinPurpose.ManageProfiles -> _state.update { it.copy(pinPrompt = null) }
            PinPurpose.OpenParental -> _state.update { it.copy(pinPrompt = null, destination = Destination.Parental) }
            PinPurpose.ChangePin -> _state.update { it.copy(pinPrompt = PinPrompt(PinPurpose.ChangePin, PinStep.EnterNew)) }
            is PinPurpose.SwitchProfile -> completeSwitch(purpose.id)
        }
        refreshSecurityFlags()
    }

    // ---- parental administration -------------------------------------------------------------------

    /** Policy changes are sensitive: administrator profile and a live PIN session are both required (PRD F06). */
    fun openParental() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.OpenParental, PinStep.Verify) else go(Destination.Parental)
    }

    /** Returns false, and asks for the PIN again, when the session expired or the caller is not an administrator. */
    fun setVisible(profile: ProfileId, ids: Collection<ContentId>, visible: Boolean): Boolean {
        if (!_state.value.isAdministrator) return false
        if (security.requiresPin()) {
            prompt(PinPurpose.ManageProfiles, PinStep.Verify)
            return false
        }
        security.touch()
        val updated = profileRepo.updatePolicy(profile) { p, policy -> PolicyEditor.setVisible(p, policy, ids, visible) }
        // Allowing or hiding is a decision, so the items leave the review queue; nothing is reviewed implicitly.
        if (updated) container.review.markReviewed(ids)
        return updated
    }

    // ---- movies and progress ---------------------------------------------------------------------

    private fun allMovies() = _state.value.movies.flatMap { it.movies }
    private fun keyOf(movie: Movie) = ProgressKey(_state.value.profile.id, movie.id)

    fun openMovies() {
        go(Destination.Movies)
        refreshContinue()
    }

    private fun refreshContinue() {
        val entry = profileRepo.state.value.active
        viewModelScope.launch {
            val progress = container.progress.continueWatching(entry.profile, entry.policy)
            val movies = allMovies().associateBy { it.id }
            val items = progress.mapNotNull { p -> movies[p.key.content]?.let { ContinueItem(it, p) } }
            _state.update { if (it.profile.id == entry.profile.id) it.copy(continueItems = items) else it }
        }
    }

    /** Opening a detail page only reads progress; it never resets it. */
    fun openDetail(id: ContentId) {
        val entry = profileRepo.state.value.active
        // Authorization is checked on every entry point, not only on the listing.
        if (!Authorization.canAccess(entry.profile, entry.policy, id)) return
        val movie = allMovies().firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            val progress = container.progress.get(ProgressKey(entry.profile.id, id))
            _state.update {
                if (it.profile.id != entry.profile.id) it else it.copy(detail = MovieDetail(movie, progress), destination = Destination.Detail)
            }
        }
    }

    private fun reloadDetail() = _state.value.detail?.let { openDetail(it.movie.id) }

    /** [startOver] is the only path that resets a saved position. */
    fun playMovie(startOver: Boolean) {
        val detail = _state.value.detail ?: return
        val movie = detail.movie
        val entry = profileRepo.state.value.active
        if (playbackUrl(movie.id) == null) return
        viewModelScope.launch {
            if (startOver) container.progress.act { startOver(ProgressKey(entry.profile.id, movie.id)) }
            val start = if (startOver) 0L else when (val d = ResumePolicy.decide(detail.progress, movie.durationMs)) {
                is ResumeDecision.Resume -> d.positionMs
                ResumeDecision.FromStart -> 0L
            }
            val prefs = container.mediaPrefs.load(entry.profile.id)
            _state.update {
                if (it.profile.id != entry.profile.id) it
                else it.copy(vod = VodRequest(movie, start, prefs), destination = Destination.Vod, playback = PlaybackStatus.Idle)
            }
        }
    }

    /** The player flushes through [exitVod]; the detail page is reloaded after the flush so it shows fresh progress. */
    fun exitVod() {
        container.progress.end()
        _state.update { it.copy(destination = Destination.Detail, vod = null) }
        reloadDetail()
    }

    fun saveMediaPreferences(preferences: MediaPreferences) =
        container.mediaPrefs.save(_state.value.profile.id, preferences)

    fun markWatched(watched: Boolean) {
        val movie = _state.value.detail?.movie ?: return
        val key = keyOf(movie)
        viewModelScope.launch {
            container.progress.act { if (watched) markWatched(key) else markUnwatched(key) }
            reloadDetail()
        }
    }

    fun removeFromContinueWatching() {
        val movie = _state.value.detail?.movie ?: return
        val key = keyOf(movie)
        viewModelScope.launch {
            container.progress.act { removeFromContinueWatching(key) }
            reloadDetail()
        }
    }

    // ---- playback ------------------------------------------------------------------------------

    /**
     * Resolves the stream locator right before playback, re-checking authorization against the
     * *current* profile (ARCHITECTURE.md section 7). Returns null for anything it may not play.
     */
    fun playbackUrl(id: ContentId?): String? {
        val entry = profileRepo.state.value.active
        if (id == null || !Authorization.canAccess(entry.profile, entry.policy, id)) return null
        return container.catalog.locatorFor(id)
    }

    fun onPlaybackStatus(status: PlaybackStatus, id: ContentId?) {
        _state.update { it.copy(playback = status) }
        // Only a channel that actually played becomes the remembered one.
        if (status == PlaybackStatus.Playing && id != null) {
            val s = _state.value
            val a = s.analog
            if (a.channelId == id) {
                container.analogPrefs.save(s.profile.id, AnalogPrefs.Saved(a.categoryId, a.channelId, a.lastChannelByCategory))
            }
        }
    }
}
