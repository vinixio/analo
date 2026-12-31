package app.analo.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.analo.android.account.AccountScreen
import app.analo.android.account.AccountViewModel
import app.analo.android.analog.AnalogScreen
import app.analo.android.analog.ChannelPanel
import app.analo.android.analog.AnalogInput
import app.analo.android.analog.AnalogUiState
import app.analo.android.analog.AnalogViewModel
import app.analo.android.analog.Destination
import app.analo.android.epg.EpgScreen
import app.analo.android.menu.QuickMenu
import app.analo.android.movies.DetailScreen
import app.analo.android.parental.ParentalScreen
import app.analo.android.ui.FavoriteNoticeBanner
import androidx.compose.ui.Alignment
import app.analo.android.movies.MoviesScreen
import app.analo.android.analog.SeriesLoad
import app.analo.android.playback.VodEpisodes
import app.analo.android.playback.VodScreen
import androidx.compose.runtime.key
import app.analo.android.playback.PlayerSurface
import app.analo.android.profiles.ProfilesScreen
import app.analo.android.security.PinDialog
import app.analo.android.series.SeriesDetailScreen
import app.analo.android.series.SeriesScreen
import app.analo.android.search.SearchScreen
import app.analo.android.ui.CompleteShell
import app.analo.android.ui.NavTab
import app.analo.android.ui.SplashScreen
import androidx.compose.runtime.Composable
import app.analo.android.settings.SettingsScreen
import app.analo.android.settings.SettingsViewModel
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.MidnightBackground

class MainActivity : ComponentActivity() {
    private val container get() = (application as AnaloApp).container

    private val viewModel: AnalogViewModel by viewModels { viewModelFactory { initializer { AnalogViewModel(container) } } }
    private val settingsViewModel: SettingsViewModel by viewModels { viewModelFactory { initializer { SettingsViewModel(container) } } }
    private val accountViewModel: AccountViewModel by viewModels { viewModelFactory { initializer { AccountViewModel(container) } } }
    private val organizeViewModel: app.analo.android.organize.OrganizeViewModel by viewModels { viewModelFactory { initializer { app.analo.android.organize.OrganizeViewModel(container) } } }

    override fun onStop() {
        super.onStop()
        // Flush this device's latest state (progress, favorites) to the account when the app leaves the foreground.
        val app = container
        if (app.account.state.value is app.analo.android.data.AccountState.SignedIn) {
            if (!isChangingConfigurations) app.scope.launch { app.sync.syncNow(force = false) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AnaloTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                // BACK: closes a PIN dialog first, then Live -> quick menu -> Live; other screens -> menu.
                BackHandler(enabled = true) { viewModel.back() }

                val live = state.destination == Destination.Live || state.destination == Destination.Menu
                val channelId = state.analog.currentChannel?.id
                val url = remember(channelId, state.catalogRevision, live, state.profile.id, state.policies[state.profile.id]) {
                    if (live) viewModel.playbackUrl(channelId) else null
                }

                // Dialogs take focus with them when they close; without this the remote would be dead (INTERACTION.md focus rules).
                val focusManager = LocalFocusManager.current
                var hasFocus by remember { mutableStateOf(false) }
                var splashDone by remember { mutableStateOf(false) }
                LaunchedEffect(state.pinPrompt == null, state.destination, splashDone) {
                    if (state.pinPrompt == null) {
                        delay(150)
                        if (!hasFocus) focusManager.moveFocus(FocusDirection.Enter)
                    }
                }
                Box(Modifier.fillMaxSize().background(Color.Black).onFocusChanged { hasFocus = it.hasFocus }) {
                    if (live && splashDone) {
                        PlayerSurface(url = url, onStatus = { viewModel.onPlaybackStatus(it, channelId) })
                    }
                    when (state.destination) {
                        Destination.Settings -> Shell(NavTab.Settings, state, viewModel) {
                            SettingsScreen(settingsViewModel, state.pinSet, viewModel::startSetPin, viewModel::openAccount, viewModel::openParental, viewModel::openOrganize, viewModel::back)
                        }
                        Destination.Account -> Shell(NavTab.Settings, state, viewModel) {
                            AccountScreen(accountViewModel, viewModel::back)
                        }
                        Destination.Profiles -> {
                            val picker = @Composable {
                                ProfilesScreen(
                                    state = state,
                                    onSwitch = viewModel::switchProfile,
                                    onManage = viewModel::requestManageProfiles,
                                    onCreate = viewModel::createProfile,
                                    onSetAvatar = { id, a -> viewModel.setProfileAvatar(id, a) },
                                    onSetStart = { id, s -> viewModel.setProfileStartScreen(id, s) },
                                    onDelete = { viewModel.deleteProfile(it) },
                                    onBack = viewModel::back,
                                )
                            }
                            // At start-up, when the Administrator was the last profile, no navigation is offered until one is chosen.
                            if (state.startupGate) MidnightBackground { picker() } else Shell(null, state, viewModel) { picker() }
                        }
                        Destination.Parental -> Shell(null, state, viewModel) {
                            ParentalScreen(state, onSetVisible = viewModel::setVisible, onBack = viewModel::back)
                        }
                        Destination.Organize -> Shell(NavTab.Settings, state, viewModel) {
                            app.analo.android.organize.OrganizeScreen(organizeViewModel, onExit = viewModel::back)
                        }
                        Destination.Guide -> Shell(NavTab.Guide, state, viewModel) {
                            EpgScreen(state, onTune = viewModel::tuneFromGuide, onSelectCategory = viewModel::loadGuideCategory)
                        }
                        Destination.Movies -> Shell(NavTab.Movies, state, viewModel) {
                            MoviesScreen(state, onOpen = viewModel::openDetail, onBack = viewModel::back)
                        }
                        Destination.Series -> Shell(NavTab.Series, state, viewModel) {
                            SeriesScreen(state, onOpen = viewModel::openSeries, onBack = viewModel::back)
                        }
                        Destination.Search -> Shell(NavTab.Search, state, viewModel) {
                            SearchScreen(state, onQueryChange = viewModel::setSearchQuery, onOpenMovie = viewModel::openDetail, onOpenSeries = viewModel::openSeries)
                        }
                        Destination.SeriesDetail -> state.seriesPage?.let { page ->
                            MidnightBackground {
                                SeriesDetailScreen(
                                    page,
                                    onPlayCard = viewModel::playSeriesCard,
                                    onSelectSeason = viewModel::selectSeason,
                                    onPlayEpisode = viewModel::playSeriesEpisode,
                                    isFavorite = page.series.id in state.favorites,
                                    onToggleFavorite = viewModel::toggleSeriesFavorite,
                                    onRetry = viewModel::retrySeries,
                                    onBack = viewModel::back,
                                )
                            }
                        }
                        Destination.Detail -> state.detail?.let { detail ->
                            MidnightBackground {
                                DetailScreen(
                                    detail,
                                    onPlay = viewModel::playMovie,
                                    isFavorite = detail.movie.id in state.favorites,
                                    onToggleFavorite = viewModel::toggleMovieFavorite,
                                    onBack = viewModel::back,
                                )
                            }
                        }
                        Destination.Vod -> state.vod?.let { request ->
                            // The locator is resolved here, after re-checking authorization for the current profile.
                            val url = remember(request) { viewModel.playbackUrl(request.contentId, request.seriesId) }
                            if (url != null) {
                                val page = state.seriesPage?.takeIf { it.series.id == request.seriesId }
                                val all = (page?.load as? SeriesLoad.Loaded)?.detail?.episodes.orEmpty()
                                val episodes = all.firstOrNull { it.id == request.contentId }?.let { current ->
                                    VodEpisodes(request.title, current, all, page?.progress.orEmpty(), viewModel::switchEpisode)
                                }
                                // A different episode is a different player: nothing of the previous one carries over.
                                key(request) {
                                    VodScreen(
                                        title = request.title,
                                        url = url,
                                        startMs = request.startMs,
                                        profile = state.profile.id,
                                        content = request.contentId,
                                        progress = container.progress,
                                        initialPreferences = request.preferences,
                                        onPreferencesChanged = viewModel::saveMediaPreferences,
                                        episodes = episodes,
                                    )
                                }
                            }
                        }
                        else -> if (!state.hasSource && !state.catalogLoading && (state.destination == Destination.Live || state.destination == Destination.Menu)) {
                            Shell(null, state, viewModel) {
                                app.analo.android.analog.NoSourceScreen(state.isAdministrator, onOpenSettings = viewModel::openSettings)
                            }
                        } else {
                            val longPress by container.remotePrefs.longPress.collectAsStateWithLifecycle()
                            AnalogScreen(
                                state = state,
                                inputEnabled = state.destination == Destination.Live && state.pinPrompt == null && !state.channelPanel,
                                longPress = longPress,
                                input = AnalogInput(
                                    onAction = viewModel::onAction,
                                    onToggleInfo = viewModel::toggleInfo,
                                    onOpenChannels = viewModel::openChannelPanel,
                                    onLongPress = viewModel::longPressOk,
                                    onHideInfo = viewModel::hideInfo,
                                    onDigit = viewModel::typeDigit,
                                    onDialSpin = viewModel::dialSpin,
                                    onDialMore = viewModel::dialMore,
                                    onDialFewer = viewModel::dialFewer,
                                    onCommitNumber = viewModel::commitNumber,
                                    onCancelNumber = viewModel::cancelNumber,
                                    onOpenMenu = viewModel::back,
                                    onToggleFavorite = viewModel::toggleChannelFavorite,
                                ),
                            )
                            if (state.destination == Destination.Live && state.channelPanel) {
                                ChannelPanel(
                                    state,
                                    onTune = viewModel::tuneFromPanel,
                                    onToggleFavorite = viewModel::togglePanelFavorite,
                                    onNeedGuide = viewModel::loadPanelGuide,
                                    onClose = viewModel::closeChannelPanel,
                                )
                            }
                            if (state.destination == Destination.Menu) {
                                QuickMenu(
                                    profileName = state.profile.name,
                                    profileAvatar = state.profile.avatar,
                                    onReturnToLive = viewModel::goLive,
                                    onOpenSearch = viewModel::openSearch,
                                    onOpenProfiles = viewModel::openProfiles,
                                    onOpenMovies = viewModel::openMovies,
                                    onOpenSeries = viewModel::openSeriesList,
                                    onOpenGuide = viewModel::openGuide,
                                    showSettings = state.isAdministrator,
                                    onOpenSettings = viewModel::openSettings,
                                    onOpenDial = viewModel::openDialFromMenu,
                                    onOpenChannels = viewModel::openChannelPanelFromMenu,
                                    channelIsFavorite = state.analog.currentChannel?.let { it.id in state.favorites },
                                    onToggleChannelFavorite = viewModel::toggleChannelFavorite,
                                )
                            }
                        }
                    }
                    if (!splashDone) SplashScreen(onFinished = { splashDone = true })
                    FavoriteNoticeBanner(state.favoriteNotice, viewModel::hideFavoriteNotice, Modifier.align(Alignment.TopEnd))
                    state.pinPrompt?.let { PinDialog(it, onSubmit = viewModel::submitPin, onCancel = viewModel::cancelPin) }
                }
            }
        }
    }
}

/** Complete-mode frame (top navigation) over the Midnight wallpaper, for browse and administration screens. */
@Composable
private fun Shell(tab: NavTab?, state: AnalogUiState, vm: AnalogViewModel, content: @Composable () -> Unit) {
    MidnightBackground {
        CompleteShell(
            active = tab,
            profileName = state.profile.name,
            profileAvatar = state.profile.avatar,
            showSettings = state.isAdministrator,
            onSelect = {
                when (it) {
                    NavTab.Search -> vm.openSearch()
                    NavTab.Movies -> vm.openMovies()
                    NavTab.Series -> vm.openSeriesList()
                    NavTab.Live -> vm.goLive()
                    NavTab.Guide -> vm.openGuide()
                    NavTab.Settings -> vm.openSettings()
                }
            },
            onOpenProfiles = vm::openProfiles,
            content = content,
        )
    }
}
