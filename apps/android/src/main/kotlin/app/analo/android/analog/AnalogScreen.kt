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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.playback.PlaybackLoader
import app.analo.android.R
import app.analo.android.epg.nowNextLines
import app.analo.android.epg.rememberNowMs
import app.analo.android.ui.importErrorText
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.RemoteLongPress
import app.analo.domain.catalog.Channel
import app.analo.domain.favorites.Favorites
import app.analo.domain.epg.NowNext
import kotlinx.coroutines.delay

private const val OVERLAY_MILLIS = 3_000L
private const val TYPING_MILLIS = 1_500L
private const val NOT_FOUND_MILLIS = 1_600L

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

private fun digitOf(code: Int): Int? = when (code) {
    in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> code - AndroidKeyEvent.KEYCODE_0
    in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> code - AndroidKeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

/** What the screen asks of the view model. Grouped so the composable keeps a short signature. */
class AnalogInput(
    val onAction: (AnalogAction) -> Unit,
    val onToggleInfo: () -> Unit,
    val onOpenChannels: () -> Unit,
    val onLongPress: (RemoteLongPress) -> Unit,
    val onHideInfo: (Int) -> Unit,
    val onDigit: (Int) -> Unit,
    val onDialSpin: (Int) -> Unit,
    val onDialMore: () -> Unit,
    val onDialFewer: () -> Unit,
    val onCommitNumber: () -> Unit,
    val onCancelNumber: () -> Unit,
    val onOpenMenu: () -> Unit,
    val onToggleFavorite: () -> Unit,
)

/** Input and overlays for analog live TV. The video itself is drawn by the PlayerSurface beneath. */
@Composable
fun AnalogScreen(
    state: AnalogUiState,
    inputEnabled: Boolean,
    longPress: RemoteLongPress,
    input: AnalogInput,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(inputEnabled) { if (inputEnabled) focus.requestFocus() }
    LaunchedEffect(state.infoRevision, state.infoVisible) {
        if (state.infoVisible) {
            delay(OVERLAY_MILLIS)
            input.onHideInfo(state.infoRevision)
        }
    }
    val entry = state.numberEntry
    // Typed digits are committed after a short pause (sooner when they cannot grow into another number); a miss clears itself.
    LaunchedEffect(entry) {
        if (entry != null && !entry.dialing) {
            delay(if (entry.notFound) NOT_FOUND_MILLIS else TYPING_MILLIS)
            if (entry.notFound) input.onCancelNumber() else input.onCommitNumber()
        }
    }

    // Only fingers put Android in touch mode, so this stays false on a television.
    val touchDial = entry?.dialing == true && LocalInputModeManager.current.inputMode == InputMode.Touch

    val channel = state.analog.currentChannel
    // OK on visible information opens the channel list on release, so that holding OK still runs the long action.
    var openListOnRelease by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .liveTouchGestures(inputEnabled && entry == null, input)
            .onKeyEvent { event ->
                val code = event.key.nativeKeyCode
                if (inputEnabled && event.type == KeyEventType.KeyUp && isOk(code) && openListOnRelease) {
                    openListOnRelease = false
                    input.onOpenChannels()
                    return@onKeyEvent true
                }
                if (!inputEnabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val nk = event.nativeKeyEvent
                digitOf(code)?.let { if (nk.repeatCount == 0) input.onDigit(it); return@onKeyEvent true }
                if (entry != null && entry.dialing) {
                    // The dial: UP/DOWN spin the last digit (holding repeats), RIGHT adds a digit, LEFT removes one, OK goes.
                    return@onKeyEvent when {
                        code == AndroidKeyEvent.KEYCODE_DPAD_UP -> { input.onDialSpin(1); true }
                        code == AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { input.onDialSpin(-1); true }
                        code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { if (nk.repeatCount == 0) input.onDialMore(); true }
                        code == AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { if (nk.repeatCount == 0) input.onDialFewer(); true }
                        isOk(code) -> { if (nk.repeatCount == 0) input.onCommitNumber(); true }
                        else -> false
                    }
                }
                if (entry != null && isOk(code)) { if (nk.repeatCount == 0) input.onCommitNumber(); return@onKeyEvent true }
                val action = keyToAction(code)
                when {
                    action != null -> { input.onAction(action); true }
                    // Long OK runs the action chosen in Settings (favorite by default); key repeats never re-trigger.
                    isOk(code) -> {
                        if (nk.isLongPress) {
                            openListOnRelease = false
                            input.onLongPress(longPress)
                        } else if (nk.repeatCount == 0) {
                            if (state.infoVisible) openListOnRelease = true else input.onToggleInfo()
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
        if (channel == null) {
            EmptyState(state)
        } else {
            // The touch dial uses the lower part of the screen, so the channel lines step aside for it.
            // Nothing shows through the channel list while it is open.
            if ((state.infoVisible || state.playback == PlaybackStatus.Error) && !touchDial && !state.channelPanel) {
                val category = state.analog.currentCategory
                val categoryName = if (category?.id == Favorites.FAVORITES_CATEGORY) stringResource(R.string.favorites_title) else category?.name.orEmpty()
                ChannelInfoOverlay(
                    channel,
                    categoryName,
                    state.epg.nowNext(channel.id, rememberNowMs()),
                    Modifier.align(Alignment.BottomStart),
                )
            }
            if (state.categoryBannerVisible && state.infoVisible && entry == null) {
                val category = state.analog.currentCategory
                val name = if (category?.id == Favorites.FAVORITES_CATEGORY) stringResource(R.string.favorites_title) else category?.name.orEmpty()
                CategoryBanner(name, state.analog.categoryPosition(), Modifier.align(Alignment.TopCenter))
            }
            if (entry != null) {
                NumberEntryOverlay(entry, entry.value?.let { state.analog.channelByNumber(it) }, Modifier.align(Alignment.TopEnd))
            }
            // Loading covers a new channel and a picture that stalls; the other two, a stream being recovered.
            val waiting = state.playback == PlaybackStatus.Loading || state.playback == PlaybackStatus.Reconnecting ||
                state.playback == PlaybackStatus.Error
            if (waiting && !state.channelPanel) {
                PlaybackLoader(stringResource(R.string.playback_reconnecting), Modifier.align(Alignment.Center))
            }
            if (touchDial) TouchDialControls(input, Modifier.align(Alignment.BottomCenter))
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

/**
 * Shown instead of live TV when no IPTV source is configured, so the app never plays anything by itself. The
 * administrator gets a button to Settings; other profiles see a neutral message with no hint about configuration.
 */
@Composable
fun NoSourceScreen(isAdministrator: Boolean, onOpenSettings: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(isAdministrator) {
        if (isAdministrator) repeat(10) {
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(100)
        }
    }
    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BasicText(
                stringResource(if (isAdministrator) R.string.no_source_title else R.string.state_restricted_empty),
                style = AnaloTheme.typography.screenTitle,
            )
            if (isAdministrator) {
                BasicText(stringResource(R.string.no_source_body), style = AnaloTheme.typography.bodySecondary)
                app.analo.android.ui.AnaloButton(stringResource(R.string.no_source_open_settings), onOpenSettings, Modifier.focusRequester(focus))
            }
        }
    }
}
