package app.analo.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.analo.android.analog.AnalogScreen
import app.analo.android.analog.AnalogViewModel
import app.analo.android.analog.Destination
import app.analo.android.menu.QuickMenu
import app.analo.android.playback.PlayerSurface
import app.analo.android.profiles.ProfilesScreen
import app.analo.android.security.PinDialog
import app.analo.android.settings.SettingsScreen
import app.analo.android.settings.SettingsViewModel
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.MidnightBackground

class MainActivity : ComponentActivity() {
    private val container get() = (application as AnaloApp).container

    private val viewModel: AnalogViewModel by viewModels { viewModelFactory { initializer { AnalogViewModel(container) } } }
    private val settingsViewModel: SettingsViewModel by viewModels { viewModelFactory { initializer { SettingsViewModel(container) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AnaloTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                // BACK: closes a PIN dialog first, then Live -> quick menu -> Live; other screens -> menu.
                BackHandler(enabled = true) { viewModel.back() }

                val live = state.destination == Destination.Live || state.destination == Destination.Menu
                val channelId = state.analog.currentChannel?.id
                val url = remember(channelId, state.catalogRevision, live, state.profile.id) {
                    if (live) viewModel.playbackUrl(channelId) else null
                }

                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (live) {
                        PlayerSurface(url = url, onStatus = { viewModel.onPlaybackStatus(it, channelId) })
                    }
                    when (state.destination) {
                        Destination.Settings -> MidnightBackground {
                            SettingsScreen(settingsViewModel, state.pinSet, viewModel::startSetPin, viewModel::back)
                        }
                        Destination.Profiles -> MidnightBackground {
                            ProfilesScreen(
                                state = state,
                                onSwitch = viewModel::switchProfile,
                                onManage = viewModel::requestManageProfiles,
                                onCreate = viewModel::createProfile,
                                onDelete = { viewModel.deleteProfile(it) },
                                onBack = viewModel::back,
                            )
                        }
                        else -> {
                            AnalogScreen(
                                state = state,
                                inputEnabled = state.destination == Destination.Live && state.pinPrompt == null,
                                onAction = viewModel::onAction,
                                onToggleInfo = viewModel::toggleInfo,
                                onHideInfo = viewModel::hideInfo,
                            )
                            if (state.destination == Destination.Menu) {
                                QuickMenu(
                                    profileName = state.profile.name,
                                    onReturnToLive = viewModel::goLive,
                                    onOpenProfiles = viewModel::openProfiles,
                                    showSettings = state.isAdministrator,
                                    onOpenSettings = viewModel::openSettings,
                                )
                            }
                        }
                    }
                    state.pinPrompt?.let { PinDialog(it, onSubmit = viewModel::submitPin, onCancel = viewModel::cancelPin) }
                }
            }
        }
    }
}
