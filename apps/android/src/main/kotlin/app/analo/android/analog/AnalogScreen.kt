package app.analo.android.analog

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.epg.nowNextLines
import app.analo.android.epg.rememberNowMs
import app.analo.android.ui.importErrorText
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.analog.AnalogAction
import app.analo.domain.catalog.Channel
import app.analo.domain.favorites.Favorites
import app.analo.domain.epg.NowNext
import kotlinx.coroutines.delay

private const val OVERLAY_MILLIS = 3_000L

/** Maps raw remote keys to semantic actions; the only place Android key codes are referenced. */
internal fun keyToAction(nativeKeyCode: Int): AnalogAction? = when (nativeKeyCode) {
    AndroidKeyEvent.KEYCODE_DPAD_UP -> AnalogAction.PreviousChannel
    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> AnalogAction.NextChannel
    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> AnalogAction.PreviousCategory
    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> AnalogAction.NextCategory
    else -> null
}

private fun isOk(code: Int) = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
    code == AndroidKeyEvent.KEYCODE_ENTER || code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER

/** Input and overlays for analog live TV. The video itself is drawn by the PlayerSurface beneath. */
@Composable
fun AnalogScreen(
    state: AnalogUiState,
    inputEnabled: Boolean,
    onAction: (AnalogAction) -> Unit,
    onToggleInfo: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHideInfo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(inputEnabled) { if (inputEnabled) focus.requestFocus() }
    LaunchedEffect(state.infoRevision, state.infoVisible) {
        if (state.infoVisible) {
            delay(OVERLAY_MILLIS)
            onHideInfo(state.infoRevision)
        }
    }

    val channel = state.analog.currentChannel
    Box(
        modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (!inputEnabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val code = event.key.nativeKeyCode
                val action = keyToAction(code)
                when {
                    action != null -> { onAction(action); true }
                    // Long OK is an optional favorites shortcut; the quick menu entry is the regular path. Key repeats never re-toggle.
                    isOk(code) -> {
                        val nk = event.nativeKeyEvent
                        if (nk.isLongPress) onToggleFavorite() else if (nk.repeatCount == 0) onToggleInfo()
                        true
                    }
                    else -> false
                }
            },
    ) {
        if (channel == null) {
            EmptyState(state)
        } else {
            if (state.infoVisible || state.playback == PlaybackStatus.Error) {
                val category = state.analog.currentCategory
                val categoryName = if (category?.id == Favorites.FAVORITES_CATEGORY) stringResource(R.string.favorites_title) else category?.name.orEmpty()
                ChannelInfoOverlay(
                    channel,
                    categoryName,
                    state.epg.nowNext(channel.id, rememberNowMs()),
                    Modifier.align(Alignment.BottomStart),
                )
            }
            if (state.playback == PlaybackStatus.Error) {
                GlassPanel(Modifier.align(Alignment.Center), tintAlpha = 0.86f) {
                    BasicText(stringResource(R.string.playback_error), style = AnaloTheme.typography.body)
                }
            }
        }
    }
}

/** Cinema Editorial: compact lower-screen typographic overlay over a dark scrim (DESIGN.md). */
@Composable
internal fun ChannelInfoOverlay(channel: Channel, category: String, nowNext: NowNext, modifier: Modifier = Modifier) {
    val number = channel.number?.let { stringResource(R.string.channel_number_format, it) }.orEmpty()
    val description = stringResource(R.string.overlay_channel_description, number, channel.name, category)
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0x990B111B), 1f to Color(0xF20B111B)))
            .padding(start = 48.dp, end = 48.dp, top = 72.dp, bottom = 40.dp)
            .semantics { contentDescription = description },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Bottom) {
            BasicText(number, style = AnaloTheme.typography.display)
            Column {
                BasicText(channel.name, style = AnaloTheme.typography.screenTitle)
                BasicText(category, style = AnaloTheme.typography.bodySecondary)
                if (!nowNext.isEmpty) nowNextLines(nowNext).forEach { BasicText(it, style = AnaloTheme.typography.metadata) }
            }
        }
    }
}

@Composable
private fun EmptyState(state: AnalogUiState) {
    val title = when {
        state.catalogLoading -> stringResource(R.string.state_loading)
        // Non-administrators never see source/Settings guidance, and nothing that hints at hidden content.
        !state.isAdministrator -> stringResource(R.string.state_restricted_empty)
        state.catalogError != null -> importErrorText(state.catalogError)
        state.hasSource -> stringResource(R.string.empty_title)
        else -> stringResource(R.string.state_no_source)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(title, style = AnaloTheme.typography.screenTitle)
            if (!state.catalogLoading && state.isAdministrator) BasicText(stringResource(R.string.empty_hint), style = AnaloTheme.typography.bodySecondary)
        }
    }
}
