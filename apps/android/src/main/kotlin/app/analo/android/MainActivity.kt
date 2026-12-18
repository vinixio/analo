package app.analo.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.analo.android.analog.AnalogScreen
import app.analo.android.analog.AnalogViewModel
import app.analo.android.menu.QuickMenu
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.MidnightBackground

class MainActivity : ComponentActivity() {
    private val viewModel: AnalogViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AnaloTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                // BACK opens the quick menu; inside the menu it returns to live (INTERACTION.md 2).
                BackHandler(enabled = true) {
                    if (state.menuOpen) viewModel.closeMenu() else viewModel.openMenu()
                }
                MidnightBackground {
                    Box {
                        AnalogScreen(
                            state = state,
                            inputEnabled = !state.menuOpen,
                            onAction = viewModel::onAction,
                            onToggleInfo = viewModel::toggleInfo,
                            onHideInfo = viewModel::hideInfo,
                        )
                        if (state.menuOpen) QuickMenu(onReturnToLive = viewModel::closeMenu)
                    }
                }
            }
        }
    }
}
