package app.analo.android.analog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.android.data.AnalogPrefs
import app.analo.android.data.CatalogRepository
import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.AnalogState
import app.analo.domain.analog.NumberEntry
import app.analo.domain.analog.RemoteLongPress
import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import app.analo.domain.catalog.MediaInfo
import app.analo.domain.catalog.Movie
import app.analo.domain.catalog.MovieCategory
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.Series
import app.analo.domain.catalog.SeriesCategory
import app.analo.domain.catalog.SeriesDetail
import app.analo.domain.profile.canAccessEpisode
import app.analo.domain.profile.filterSeries
import app.analo.domain.progress.SeriesContinueCard
import app.analo.domain.progress.SeriesContinueWatching
import app.analo.domain.progress.ProgressStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import app.analo.domain.profile.StartScreen
import app.analo.domain.security.PinPolicy
import app.analo.domain.security.PinResult
import app.analo.providers.ImportFailureReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Destination { Live, Menu, Settings, Account, Profiles, Movies, Detail, Vod, Parental, Series, SeriesDetail, Episode, Guide, Organize, Search }

/** A Continue Watching card: the movie plus its saved progress. */
data class ContinueItem(val movie: Movie, val progress: PlaybackProgress)

data class MovieDetail(val movie: Movie, val progress: PlaybackProgress?, val info: MediaInfo = MediaInfo.Empty)

/** Transient confirmation of a favorites toggle. */
data class FavoriteNotice(val added: Boolean, val revision: Int)

/** What the VOD player was asked to open. [startMs] is already clamped by the resume policy. */
data class VodRequest(
    val contentId: ContentId,
    val title: String,
    val startMs: Long,
    val preferences: MediaPreferences,
    /** Set for episodes: authorization is decided by the series, and BACK returns to the episode page. */
    val seriesId: ContentId? = null,
)

sealed interface SeriesLoad {
    data object Loading : SeriesLoad
    data class Failed(val reason: ImportFailureReason) : SeriesLoad
    data class Loaded(val detail: SeriesDetail) : SeriesLoad
}

/** Series page state. [card] is the single Continue Watching entry of this series, if any. */
data class SeriesPage(
    val series: Series,
    val load: SeriesLoad = SeriesLoad.Loading,
    val progress: Map<ContentId, PlaybackProgress> = emptyMap(),
    val card: SeriesContinueCard? = null,
    val season: Int? = null,
    /** Last opened episode, so focus returns to it when coming back from the episode page. */
    val focusEpisode: ContentId? = null,
)

data class EpisodePage(val episode: Episode, val series: Series, val progress: PlaybackProgress?)

enum class PlaybackStatus { Idle, Loading, Reconnecting, Playing, Error }

/** What a successful PIN entry unlocks. */
sealed interface PinPurpose {
    data object ManageProfiles : PinPurpose
    data object OpenParental : PinPurpose
    data object OpenOrganize : PinPurpose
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
    val series: List<SeriesCategory> = emptyList(),
    val seriesContinue: List<SeriesContinueCard> = emptyList(),
    val seriesPage: SeriesPage? = null,
    val episodePage: EpisodePage? = null,
    /** Last opened series on the list, so focus returns to it. */
    val lastSeriesId: ContentId? = null,
    val searchQuery: String = "",
    /** Title last opened from search, so focus returns to it. */
    val lastSearchId: ContentId? = null,
    /** [Destination.Search] while a title page was reached from search, so BACK returns there. */
    val detailOrigin: Destination? = null,
    val policies: Map<ProfileId, app.analo.domain.profile.ParentalPolicy> = emptyMap(),
    /** Catalog ids the administrator has not decided on yet (review queue). */
    val pendingReview: List<ContentId> = emptyList(),
    /** Active profile's favorites (raw preference). Only the authorized subsets below are ever displayed. */
    val favorites: Favorites = Favorites(),
    val favoriteMovies: List<Movie> = emptyList(),
    val favoriteSeries: List<Series> = emptyList(),
    /** Short confirmation after a favorites change; [FavoriteNotice.revision] restarts its dismissal timer. */
    val favoriteNotice: FavoriteNotice? = null,
    /** Program guide, already limited to channels the active profile may see. */
    val epg: app.analo.domain.epg.EpgGuide = app.analo.domain.epg.EpgGuide.Empty,
    val guideLoading: Boolean = false,
    /** Digits being typed or dialed to jump to a channel number, or null. */
    val numberEntry: NumberEntry? = null,
    /**
     * True from app start when the remembered profile was the Administrator: nothing but the profile picker is
     * reachable until a profile is chosen (the Administrator one with its PIN, when a PIN exists).
     */
    val startupGate: Boolean = false,
    /** Set right after a category change so the screen can name the new category; cleared with the info overlay. */
    val categoryBannerVisible: Boolean = false,
    /** The side list of categories and channels is open over live TV. */
    val channelPanel: Boolean = false,
) {
    val isAdministrator: Boolean get() = profile.role == ProfileRole.Administrator && !startupGate
}

class AnalogViewModel(private val container: AppContainer) : ViewModel() {
    private companion object {
        const val EPG_DEBOUNCE_MS = 400L
        const val GUIDE_MAX_CHANNELS = 400
    }

    private val security = container.security
    private val profileRepo = container.profiles
    private val _state = MutableStateFlow(
        profileRepo.state.value.active.profile.let { p ->
            val gate = p.role == ProfileRole.Administrator
            AnalogUiState(
                AnalogState.initial(emptyList()), p,
                destination = if (gate) Destination.Profiles else startDestination(p),
                startupGate = gate,
            )
        },
    )
    val state: StateFlow<AnalogUiState> = _state
    private var restoredKey: Pair<Int, ProfileId>? = null
    private var firstPinEntry: String? = null

    /** Where a profile opens. Movies and series need no player, so nothing starts playing behind them. */
    private fun startDestination(p: Profile) = when (p.startScreen) {
        StartScreen.Live -> Destination.Live
        StartScreen.Movies -> Destination.Movies
        StartScreen.Series -> Destination.Series
    }

    private fun refreshFor(d: Destination) {
        if (d == Destination.Movies) refreshContinue() else if (d == Destination.Series) refreshSeriesContinue()
    }

    init {
        refreshFor(_state.value.destination)
        viewModelScope.launch {
            // Re-evaluated whenever the catalog or the active profile changes.
            kotlinx.coroutines.flow.combine(container.catalog.snapshot, profileRepo.state, container.review.reviewed, container.sync.revision, container.layout.state) { c, p, r, _, l -> Inputs(c, p, r, l) }
                .collect { apply(it.snap, it.profiles, it.reviewed, it.layout) }
        }
        viewModelScope.launch {
            // A sync that changed local data (progress, favorites) also refreshes the Continue Watching shelves.
            container.sync.revision.drop(1).collect { refreshContinue(); refreshSeriesContinue() }
        }
        viewModelScope.launch {
            // Now/next for the tuned channel, debounced so fast zapping does not fire a request per step.
            _state.map { it.analog.currentChannel?.id to it.catalogRevision }.distinctUntilChanged()
                .collectLatest { (id, _) ->
                    if (id != null) { delay(EPG_DEBOUNCE_MS); fetchEpg(listOf(id)) }
                }
        }
    }

    private fun apply(
        snap: app.analo.android.data.CatalogSnapshot,
        profiles: app.analo.android.data.ProfilesState,
        reviewed: Set<ContentId>,
        layout: app.analo.domain.layout.CatalogLayout,
    ) {
        val entry = profiles.active
        // The household layout (hide, order, number) applies first, so a hidden item is gone for every profile and can never be allowed.
        val liveCategories = layout.applyLive(snap.catalog.categories)
        val movieCategories = layout.applyMovies(snap.catalog.movies)
        val seriesCategories = layout.applySeries(snap.catalog.series)
        val sourceIds = snap.catalog.categories.flatMap { c -> c.channels.map { it.id } } +
            snap.catalog.movies.flatMap { c -> c.movies.map { it.id } } +
            snap.catalog.series.flatMap { c -> c.series.map { it.id } }
        // Forget reviews only for content the source dropped; hidden content keeps its review state.
        if (!snap.loading) container.review.forgetUnknown(sourceIds)
        // Hidden content is not queued for parental review.
        val catalogIds = liveCategories.flatMap { c -> c.channels.map { it.id } } +
            movieCategories.flatMap { c -> c.movies.map { it.id } } +
            seriesCategories.flatMap { c -> c.series.map { it.id } }
        val favorites = container.favorites.load(entry.profile.id)
        // The virtual Favorites category comes first and only exists when non-empty; it is re-authorized, never trusted.
        val visible = listOfNotNull(favorites.channelCategory(entry.profile, entry.policy, liveCategories)) +
            Authorization.filter(entry.profile, entry.policy, liveCategories)
        val visibleMovies = Authorization.filterMovies(entry.profile, entry.policy, movieCategories)
        val visibleSeries = Authorization.filterSeries(entry.profile, entry.policy, seriesCategories)
        _state.update { s ->
            val switched = s.profile.id != entry.profile.id
            // Live policy recheck: leave a movie page or player the active profile may no longer open.
            fun stops(id: ContentId?) = PlaybackGuard.recheck(entry.profile, entry.policy, id) == PlaybackCheck.Stop
            // Episodes are authorized through their series.
            val vodStopped = s.vod != null && stops(s.vod.seriesId ?: s.vod.contentId)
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
                series = visibleSeries,
                favorites = favorites,
                favoriteMovies = favorites.select(entry.profile, entry.policy, visibleMovies.flatMap { it.movies }) { it.id },
                favoriteSeries = favorites.select(entry.profile, entry.policy, visibleSeries.flatMap { it.series }) { it.id },
                favoriteNotice = if (switched) null else s.favoriteNotice,
                // Another profile's series cards and pages never survive a switch.
                seriesContinue = if (switched) emptyList() else s.seriesContinue,
                seriesPage = if (switched) null else s.seriesPage,
                episodePage = if (switched) null else s.episodePage,
                lastSeriesId = if (switched) null else s.lastSeriesId,
                searchQuery = if (switched) "" else s.searchQuery,
                lastSearchId = if (switched) null else s.lastSearchId,
                detailOrigin = if (switched) null else s.detailOrigin,
                policies = profiles.entries.associate { it.profile.id to it.policy },
                pendingReview = ReviewQueue.pending(catalogIds, reviewed),
                // Never keep another profile's cards, details or player request after a switch.
                continueItems = if (switched) emptyList() else s.continueItems,
                detail = if (switched || detailStopped || vodStopped) null else s.detail,
                vod = if (switched || vodStopped) null else s.vod,
                destination = if (vodStopped || detailStopped) Destination.Movies else s.destination,
                playback = if (switched) PlaybackStatus.Idle else s.playback,
                infoVisible = if (switched) false else s.infoVisible,
                channelPanel = !switched && s.channelPanel,
                epg = if (switched) app.analo.domain.epg.EpgGuide.Empty else s.epg.authorizedFor(entry.profile, entry.policy),
                catalogLoading = snap.loading,
                catalogError = snap.error,
                hasSource = snap.hasSource,
                catalogRevision = snap.revision,
                pinSet = security.isPinSet,
                canManageProfiles = entry.profile.role == ProfileRole.Administrator && !s.startupGate,
            )
        }
    }

    private fun refreshSecurityFlags() = _state.update {
        it.copy(pinSet = security.isPinSet, canManageProfiles = it.isAdministrator)
    }

    // ---- analog navigation -------------------------------------------------------------------

    fun onAction(action: AnalogAction) = _state.update { s ->
        if (s.destination != Destination.Live || s.pinPrompt != null || s.channelPanel) return@update s
        val next = s.analog.reduce(action)
        val category = action == AnalogAction.NextCategory || action == AnalogAction.PreviousCategory
        if (next == s.analog) s
        else s.copy(
            analog = next, infoVisible = true, infoRevision = s.infoRevision + 1, playback = PlaybackStatus.Loading,
            numberEntry = null, categoryBannerVisible = category,
        )
    }

    fun toggleInfo() = _state.update { s ->
        if (s.destination != Destination.Live || s.analog.currentChannel == null) s
        else s.copy(infoVisible = !s.infoVisible, infoRevision = s.infoRevision + 1)
    }

    fun hideInfo(revision: Int) = _state.update { s ->
        if (s.infoRevision == revision) s.copy(infoVisible = false, categoryBannerVisible = false) else s
    }

    // ---- channel list ----------------------------------------------------------------------------

    fun openChannelPanel() = _state.update { s ->
        if (s.destination != Destination.Live || s.pinPrompt != null || s.analog.currentChannel == null) s
        else s.copy(channelPanel = true, infoVisible = false, categoryBannerVisible = false, numberEntry = null)
    }

    /** Quick-menu entry: return to live and open the list in one step. */
    fun openChannelPanelFromMenu() {
        goLive()
        openChannelPanel()
    }

    fun closeChannelPanel() = _state.update { it.copy(channelPanel = false) }

    fun tuneFromPanel(category: app.analo.domain.catalog.CategoryId, channel: ContentId) = _state.update { s ->
        val next = s.analog.withChannelIn(category, channel)
        if (next == s.analog) s.copy(channelPanel = false, infoVisible = true, infoRevision = s.infoRevision + 1)
        else tuned(s, next).copy(channelPanel = false)
    }

    /** Editing favorites from the list never retunes, even when the tuned channel leaves the Favorites category. */
    fun togglePanelFavorite(channel: ContentId) {
        val watching = _state.value.analog.currentChannel?.id ?: return
        if (toggleFavorite(channel)) _state.update { s ->
            if (s.analog.currentChannel?.id == watching) s else s.copy(analog = s.analog.withChannel(watching))
        }
    }

    /** Program names for the rows on screen; only authorized channels are ever requested. */
    fun loadPanelGuide(channels: List<ContentId>) {
        if (channels.isNotEmpty()) viewModelScope.launch { fetchEpg(channels) }
    }

    // ---- direct channel access -------------------------------------------------------------------

    private fun liveReady(s: AnalogUiState) = s.destination == Destination.Live && s.pinPrompt == null && s.analog.channelNumbers().isNotEmpty()

    private fun tuned(s: AnalogUiState, next: AnalogState) =
        s.copy(analog = next, infoVisible = true, infoRevision = s.infoRevision + 1, playback = PlaybackStatus.Loading, numberEntry = null, categoryBannerVisible = false)

    /** A digit from the remote's number keys. Commits immediately when the number cannot grow into another channel. */
    fun typeDigit(digit: Int) = _state.update { s ->
        if (!liveReady(s)) return@update s
        val entry = (s.numberEntry ?: NumberEntry()).typed(digit)
        if (entry.digits.isEmpty()) return@update s.copy(numberEntry = entry.takeIf { s.numberEntry != null })
        if (!entry.dialing && entry.isUnambiguous(s.analog.channelNumbers())) commit(s, entry)
        else s.copy(numberEntry = entry, infoVisible = false)
    }

    /** Opens the on-screen dial for remotes without number keys. */
    fun startDial() = _state.update { s ->
        if (!liveReady(s)) s else s.copy(numberEntry = NumberEntry.dial(), infoVisible = false)
    }

    /** Quick-menu shortcut: return to live and open the on-screen dial in one step. */
    fun openDialFromMenu() = _state.update { s ->
        val live = s.copy(destination = Destination.Live)
        if (!liveReady(live)) live else live.copy(numberEntry = NumberEntry.dial(), infoVisible = false)
    }

    fun dialSpin(step: Int) = _state.update { s -> s.numberEntry?.takeIf { it.dialing }?.let { s.copy(numberEntry = it.spin(step)) } ?: s }
    fun dialMore() = _state.update { s -> s.numberEntry?.takeIf { it.dialing }?.let { s.copy(numberEntry = it.moreDigits()) } ?: s }
    fun dialFewer() = _state.update { s -> s.numberEntry?.takeIf { it.dialing }?.let { s.copy(numberEntry = it.fewerDigits()) } ?: s }

    /** OK, or the typing pause elapsed: tune to the entered number if an authorized channel has it. */
    fun commitNumber() = _state.update { s ->
        val entry = s.numberEntry ?: return@update s
        if (entry.notFound) s.copy(numberEntry = null) else commit(s, entry)
    }

    private fun commit(s: AnalogUiState, entry: NumberEntry): AnalogUiState {
        val number = entry.value ?: return s.copy(numberEntry = null)
        val next = s.analog.withNumber(number)
        return when {
            next == null -> s.copy(numberEntry = entry.copy(dialing = false, notFound = true).takeIf { !entry.dialing } ?: entry)
            next == s.analog -> s.copy(numberEntry = null, infoVisible = true, infoRevision = s.infoRevision + 1)
            else -> tuned(s, next)
        }
    }

    fun cancelNumber() = _state.update { it.copy(numberEntry = null) }

    /** Back to the channel watched before this one. */
    fun previousChannel() = _state.update { s ->
        if (s.destination != Destination.Live || s.pinPrompt != null) return@update s
        s.analog.withPreviousChannel()?.let { tuned(s, it) } ?: s
    }

    fun longPressOk(action: RemoteLongPress) {
        when (action) {
            RemoteLongPress.ToggleFavorite -> toggleChannelFavorite()
            RemoteLongPress.GoToChannel -> startDial()
            RemoteLongPress.PreviousChannel -> previousChannel()
            RemoteLongPress.Guide -> if (_state.value.destination == Destination.Live) openGuide()
            RemoteLongPress.Nothing -> Unit
        }
    }

    fun back() {
        val s = _state.value
        if (s.numberEntry != null) { cancelNumber(); return }
        if (s.pinPrompt != null) { cancelPin(); return }
        if (s.channelPanel) { closeChannelPanel(); return }
        // Until a profile is chosen there is nowhere to go back to.
        if (s.startupGate) return
        when (s.destination) {
            Destination.Vod -> { exitVod(); return }
            Destination.Detail -> { refreshContinue() }
            Destination.SeriesDetail -> { refreshSeriesContinue() }
            Destination.Episode -> { reloadSeriesPage() }
            else -> Unit
        }
        _state.update {
            when (it.destination) {
                Destination.Live -> it.copy(destination = Destination.Menu, infoVisible = false)
                Destination.Menu -> it.copy(destination = Destination.Live)
                Destination.Account, Destination.Parental, Destination.Organize -> it.copy(destination = Destination.Settings)
                Destination.Settings, Destination.Profiles, Destination.Movies, Destination.Series, Destination.Guide, Destination.Search ->
                    it.copy(destination = Destination.Menu)
                Destination.Detail -> it.copy(destination = it.detailOrigin ?: Destination.Movies)
                Destination.SeriesDetail -> it.copy(destination = it.detailOrigin ?: Destination.Series, seriesPage = null)
                Destination.Episode -> it.copy(destination = Destination.SeriesDetail, episodePage = null)
                Destination.Vod -> it.copy(destination = Destination.Detail)
            }
        }
    }

    fun goLive() = _state.update { it.copy(destination = Destination.Live) }

    // ---- program guide ------------------------------------------------------------------------------

    /** Loads guide data for [ids]. Only channels the active profile may access are ever requested or kept. */
    private suspend fun fetchEpg(ids: List<ContentId>) {
        val entry = profileRepo.state.value.active
        val allowed = ids.filter { Authorization.canAccess(entry.profile, entry.policy, it) }
        if (allowed.isEmpty()) return
        val guide = container.epg.load(allowed, _state.value.catalogRevision)
        val now = profileRepo.state.value.active
        _state.update { s ->
            if (s.profile.id != now.profile.id) s
            else s.copy(epg = (s.epg + guide).authorizedFor(now.profile, now.policy))
        }
    }

    fun openGuide() {
        val channels = _state.value.analog.currentCategory?.channels.orEmpty().map { it.id }.take(GUIDE_MAX_CHANNELS)
        _state.update { it.copy(destination = Destination.Guide, guideLoading = true) }
        viewModelScope.launch {
            try { fetchEpg(channels) } finally { _state.update { it.copy(guideLoading = false) } }
        }
    }

    /** Loads the guide of another category while browsing the guide tabs. Only authorized channels are requested. */
    fun loadGuideCategory(id: app.analo.domain.catalog.CategoryId) {
        val channels = _state.value.analog.categories.firstOrNull { it.id == id }?.channels.orEmpty().map { it.id }.take(GUIDE_MAX_CHANNELS)
        if (channels.isEmpty()) return
        _state.update { it.copy(guideLoading = true) }
        viewModelScope.launch {
            try { fetchEpg(channels) } finally { _state.update { it.copy(guideLoading = false) } }
        }
    }

    /** Tunes to a channel chosen in the guide and returns to live TV. Unknown or unauthorized ids change nothing. */
    fun tuneFromGuide(id: ContentId) = _state.update { s ->
        val next = s.analog.withChannel(id)
        if (next == s.analog) s.copy(destination = Destination.Live)
        else s.copy(analog = next, destination = Destination.Live, infoVisible = true, infoRevision = s.infoRevision + 1, playback = PlaybackStatus.Loading)
    }

    // ---- protected navigation ------------------------------------------------------------------

    /** The account screen lives under Settings, so it needs the same administrator session. */
    fun openAccount() { if (_state.value.isAdministrator) go(Destination.Account) }

    fun openSettings() {
        if (!_state.value.isAdministrator) return
        go(Destination.Settings) // Settings are not PIN-protected; only parental controls and the Admin profile are.
    }

    fun openProfiles() = go(Destination.Profiles)

    fun openSearch() = _state.update { it.copy(destination = Destination.Search, lastSearchId = null) }

    fun setSearchQuery(query: String) = _state.update { it.copy(searchQuery = query, lastSearchId = null) }

    /** Remembers where a title page was opened from. Reloading an open page leaves it unchanged. */
    private fun AnalogUiState.originFor(id: ContentId) = when (destination) {
        Destination.Search -> copy(detailOrigin = Destination.Search, lastSearchId = id)
        Destination.Movies, Destination.Series -> copy(detailOrigin = null)
        else -> this
    }

    /** Admin-only management mode on the profiles screen. */
    fun requestManageProfiles() {
        if (!_state.value.isAdministrator) return
        refreshSecurityFlags()
    }

    fun startSetPin() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.ChangePin, PinStep.Verify) else prompt(PinPurpose.ChangePin, PinStep.EnterNew)
    }

    fun switchProfile(id: ProfileId) {
        val target = profileRepo.state.value.profiles.firstOrNull { it.id == id } ?: return
        if (target.id == _state.value.profile.id && !_state.value.startupGate) { openStart(target); return }
        // Administrator profiles are protected once a PIN exists; others never expose admin rights.
        if (target.role == ProfileRole.Administrator && security.requiresPin()) {
            prompt(PinPurpose.SwitchProfile(id), PinStep.Verify)
        } else completeSwitch(id)
    }

    private fun openStart(p: Profile) {
        val d = startDestination(p)
        go(d)
        refreshFor(d)
    }

    private fun completeSwitch(id: ProfileId) {
        // Leaving an administrator profile always ends the admin session.
        container.progress.end()
        if (_state.value.isAdministrator) security.lock()
        profileRepo.setActive(id)
        val target = profileRepo.state.value.profiles.first { it.id == id }
        _state.update { it.copy(destination = startDestination(target), pinPrompt = null, startupGate = false) }
        refreshFor(startDestination(target))
        refreshSecurityFlags()
    }

    fun setProfileAvatar(id: ProfileId, avatar: Int): Boolean {
        if (!_state.value.canManageProfiles) return false
        security.touch()
        return profileRepo.setAvatar(id, avatar)
    }

    fun createProfile(name: String, role: ProfileRole, avatar: Int = 0): Boolean {
        if (!_state.value.canManageProfiles) return false
        security.touch()
        return profileRepo.create(name, role, avatar)
    }

    fun setProfileStartScreen(id: ProfileId, screen: StartScreen): Boolean {
        if (!_state.value.canManageProfiles) return false
        security.touch()
        return profileRepo.setStartScreen(id, screen)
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
            PinPurpose.ManageProfiles -> _state.update { it.copy(pinPrompt = null) }
            PinPurpose.OpenParental -> _state.update { it.copy(pinPrompt = null, destination = Destination.Parental) }
            PinPurpose.OpenOrganize -> _state.update { it.copy(pinPrompt = null, destination = Destination.Organize) }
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

    /** Organizing the catalog hides content from every profile, so it needs the administrator and a live PIN session. */
    fun openOrganize() {
        if (!_state.value.isAdministrator) return
        if (security.requiresPin()) prompt(PinPurpose.OpenOrganize, PinStep.Verify) else go(Destination.Organize)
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
        _state.update { it.originFor(id) }
        viewModelScope.launch {
            val progress = container.progress.get(ProgressKey(entry.profile.id, id))
            _state.update {
                if (it.profile.id != entry.profile.id) it else it.copy(detail = MovieDetail(movie, progress, it.detail?.takeIf { d -> d.movie.id == id }?.info ?: MediaInfo.Empty), destination = Destination.Detail)
            }
            // Descriptive metadata arrives later and is optional; the page is usable without it.
            val info = container.catalog.loadMovieInfo(id)
            _state.update { s -> if (s.profile.id == entry.profile.id && s.detail?.movie?.id == id) s.copy(detail = s.detail.copy(info = info)) else s }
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
                else it.copy(vod = VodRequest(movie.id, movie.title, start, prefs), destination = Destination.Vod, playback = PlaybackStatus.Idle)
            }
        }
    }

    /** The player flushes through [exitVod]; the detail page is reloaded after the flush so it shows fresh progress. */
    fun exitVod() {
        container.progress.end()
        val episode = _state.value.vod?.seriesId != null
        _state.update { it.copy(destination = if (episode) Destination.Episode else Destination.Detail, vod = null) }
        if (episode) reloadEpisode() else reloadDetail()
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

    // ---- series --------------------------------------------------------------------------------

    private fun allSeries() = _state.value.series.flatMap { it.series }

    fun openSeriesList() {
        go(Destination.Series)
        refreshSeriesContinue()
    }

    /** One card per series: the most recent episode in progress, or the next unwatched one after a completed episode. */
    private fun refreshSeriesContinue() {
        val entry = profileRepo.state.value.active
        viewModelScope.launch {
            val progress = container.progress.listForProfile(entry.profile.id)
            val known = allSeries().associateBy { it.id }
            val candidates = container.seriesPrefs.recent(entry.profile.id).mapNotNull { known[it] }
                .filter { Authorization.canAccess(entry.profile, entry.policy, it.id) }
            val details = coroutineScope {
                candidates.map { s -> async { container.catalog.loadSeries(s.id).getOrNull() } }.awaitAll().filterNotNull()
            }
            val cards = SeriesContinueWatching.cards(details, progress, entry.profile, entry.policy)
            _state.update { if (it.profile.id == entry.profile.id) it.copy(seriesContinue = cards) else it }
        }
    }

    /** Opens a series page. Authorization is checked here, not only when the list was drawn. */
    fun openSeries(id: ContentId) {
        val entry = profileRepo.state.value.active
        if (!Authorization.canAccess(entry.profile, entry.policy, id)) return
        val series = allSeries().firstOrNull { it.id == id } ?: return
        _state.update { it.originFor(id).copy(seriesPage = SeriesPage(series), destination = Destination.SeriesDetail, lastSeriesId = id) }
        loadSeriesPage(series)
    }

    fun retrySeries() = _state.value.seriesPage?.let { loadSeriesPage(it.series) }

    private fun reloadSeriesPage() = _state.value.seriesPage?.let { loadSeriesPage(it.series) }

    private fun loadSeriesPage(series: Series) {
        val entry = profileRepo.state.value.active
        viewModelScope.launch {
            _state.update { s -> s.seriesPage?.takeIf { it.series.id == series.id }?.let { p -> s.copy(seriesPage = p.copy(load = if (p.load is SeriesLoad.Loaded) p.load else SeriesLoad.Loading)) } ?: s }
            val result = container.catalog.loadSeries(series.id)
            val progress = container.progress.listForProfile(entry.profile.id).associateBy { it.key.content }
            _state.update { s ->
                val page = s.seriesPage
                if (s.profile.id != entry.profile.id || page == null || page.series.id != series.id) s
                else result.fold(
                    onSuccess = { detail ->
                        val card = SeriesContinueWatching.pick(detail, progress)
                        val season = page.season?.takeIf { n -> detail.seasons.any { it.number == n } }
                            ?: card?.episode?.seasonNumber ?: detail.seasons.firstOrNull()?.number
                        s.copy(seriesPage = page.copy(load = SeriesLoad.Loaded(detail), progress = progress, card = card, season = season))
                    },
                    onFailure = { e -> s.copy(seriesPage = page.copy(load = SeriesLoad.Failed(CatalogRepository.reasonOf(e)))) },
                )
            }
        }
    }

    fun selectSeason(number: Int) = _state.update { s -> s.seriesPage?.let { s.copy(seriesPage = it.copy(season = number)) } ?: s }

    private fun loadedDetail(): SeriesDetail? = (_state.value.seriesPage?.load as? SeriesLoad.Loaded)?.detail

    fun openEpisode(id: ContentId) {
        val entry = profileRepo.state.value.active
        val page = _state.value.seriesPage ?: return
        if (!Authorization.canAccessEpisode(entry.profile, entry.policy, page.series.id)) return
        val episode = loadedDetail()?.episodes?.firstOrNull { it.id == id } ?: return
        _state.update { s ->
            if (s.profile.id != entry.profile.id) s
            else s.copy(
                episodePage = EpisodePage(episode, page.series, page.progress[id]),
                seriesPage = page.copy(focusEpisode = id),
                destination = Destination.Episode,
            )
        }
    }

    private fun reloadEpisode() {
        val entry = profileRepo.state.value.active
        val page = _state.value.episodePage ?: return
        viewModelScope.launch {
            val progress = container.progress.get(ProgressKey(entry.profile.id, page.episode.id))
            _state.update { s ->
                if (s.profile.id != entry.profile.id) s else s.copy(episodePage = s.episodePage?.takeIf { it.episode.id == page.episode.id }?.copy(progress = progress) ?: s.episodePage)
            }
            reloadSeriesPage()
        }
    }

    /** Plays the card of the series page (resume, or the next unwatched episode). */
    fun playSeriesCard(startOver: Boolean) {
        val page = _state.value.seriesPage ?: return
        val episode = page.card?.episode ?: loadedDetail()?.episodes?.firstOrNull() ?: return
        playEpisode(episode, page.progress[episode.id], startOver)
    }

    fun playOpenEpisode(startOver: Boolean) {
        val page = _state.value.episodePage ?: return
        playEpisode(page.episode, page.progress, startOver)
    }

    /** [startOver] is the only path that resets a saved episode position. */
    private fun playEpisode(episode: Episode, progress: PlaybackProgress?, startOver: Boolean) {
        val entry = profileRepo.state.value.active
        if (playbackUrl(episode.id, episode.seriesId) == null) return
        viewModelScope.launch {
            if (startOver) container.progress.act { startOver(ProgressKey(entry.profile.id, episode.id)) }
            val start = if (startOver) 0L else when (val d = ResumePolicy.decide(progress, episode.durationMs)) {
                is ResumeDecision.Resume -> d.positionMs
                ResumeDecision.FromStart -> 0L
            }
            val prefs = container.mediaPrefs.load(entry.profile.id)
            container.seriesPrefs.remember(entry.profile.id, episode.seriesId)
            val title = _state.value.seriesPage?.series?.title.orEmpty()
            _state.update {
                if (it.profile.id != entry.profile.id) it
                else it.copy(
                    vod = VodRequest(episode.id, title, start, prefs, episode.seriesId),
                    episodePage = EpisodePage(episode, it.seriesPage?.series ?: Series(episode.seriesId, title), progress),
                    destination = Destination.Vod,
                    playback = PlaybackStatus.Idle,
                )
            }
        }
    }

    fun markEpisodeWatched(watched: Boolean) {
        val entry = profileRepo.state.value.active
        val episode = _state.value.episodePage?.episode ?: return
        val key = ProgressKey(entry.profile.id, episode.id)
        viewModelScope.launch {
            container.progress.act { if (watched) markWatched(key) else markUnwatched(key) }
            if (watched) container.seriesPrefs.remember(entry.profile.id, episode.seriesId)
            reloadEpisode()
        }
    }

    fun removeSeriesFromContinueWatching() {
        val entry = profileRepo.state.value.active
        val card = _state.value.seriesPage?.card ?: return
        viewModelScope.launch {
            container.progress.act { removeFromContinueWatching(ProgressKey(entry.profile.id, card.anchor)) }
            reloadSeriesPage()
        }
    }

    // ---- favorites -----------------------------------------------------------------------------

    /** Toggles the live channel currently tuned. Shows the info overlay so the viewer sees which channel changed. */
    fun toggleChannelFavorite() {
        val id = _state.value.analog.currentChannel?.id ?: return
        if (toggleFavorite(id)) _state.update { it.copy(infoVisible = true, infoRevision = it.infoRevision + 1) }
    }

    fun toggleMovieFavorite() { _state.value.detail?.movie?.id?.let(::toggleFavorite) }

    fun toggleSeriesFavorite() { _state.value.seriesPage?.series?.id?.let(::toggleFavorite) }

    fun hideFavoriteNotice(revision: Int) = _state.update { s ->
        if (s.favoriteNotice?.revision == revision) s.copy(favoriteNotice = null) else s
    }

    /**
     * Favorites are a preference, not a permission: adding re-checks authorization (default-deny), removing is
     * always allowed. The committed set is then re-derived through the same filters as the catalog.
     */
    private fun toggleFavorite(id: ContentId): Boolean {
        val entry = profileRepo.state.value.active
        val current = container.favorites.load(entry.profile.id)
        if (id !in current && !Authorization.canAccess(entry.profile, entry.policy, id)) return false
        val next = current.toggle(id)
        container.favorites.save(entry.profile.id, next)
        apply(container.catalog.snapshot.value, profileRepo.state.value, container.review.reviewed.value, container.layout.state.value)
        _state.update { it.copy(favoriteNotice = FavoriteNotice(id in next, (it.favoriteNotice?.revision ?: 0) + 1)) }
        return true
    }

    // ---- playback ------------------------------------------------------------------------------

    /**
     * Resolves the stream locator right before playback, re-checking authorization against the
     * *current* profile (ARCHITECTURE.md section 7). Returns null for anything it may not play.
     * Episodes pass their [seriesId]: they inherit the series decision and are never authorized by their own id.
     */
    fun playbackUrl(id: ContentId?, seriesId: ContentId? = null): String? {
        val entry = profileRepo.state.value.active
        if (id == null) return null
        val allowed = if (seriesId != null) Authorization.canAccessEpisode(entry.profile, entry.policy, seriesId)
        else Authorization.canAccess(entry.profile, entry.policy, id)
        if (!allowed) return null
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

/** Everything [AnalogViewModel] re-evaluates the visible catalog from. */
private data class Inputs(
    val snap: app.analo.android.data.CatalogSnapshot,
    val profiles: app.analo.android.data.ProfilesState,
    val reviewed: Set<ContentId>,
    val layout: app.analo.domain.layout.CatalogLayout,
)
