package app.analo.android.playback

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background

import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.analo.android.R
import app.analo.android.data.ProgressService
import app.analo.android.ui.formatClock
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.preferences.LanguageOptions
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.profile.ProfileId
import app.analo.domain.progress.FlushReason
import app.analo.domain.progress.PlaybackSample
import kotlinx.coroutines.delay
import java.util.Locale

private const val SEEK_STEP_MS = 10_000L
private const val OVERLAY_MS = 3_000L
private const val TICK_MS = 500L

/**
 * Full-screen VOD player (INTERACTION.md "VOD"). With controls hidden, directions only reveal them and OK toggles
 * play/pause; with controls visible, seeking works only on the focused timeline. Progress goes through the session
 * aware checkpoint writer, and non-seekable media never writes or seeks.
 */
@OptIn(UnstableApi::class)
@Composable
fun VodScreen(
    title: String,
    url: String,
    startMs: Long,
    profile: ProfileId,
    content: ContentId,
    progress: ProgressService,
    initialPreferences: MediaPreferences,
    onPreferencesChanged: (MediaPreferences) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var preferences by remember { mutableStateOf(initialPreferences) }
    var overlayVisible by remember { mutableStateOf(true) }
    var overlayRevision by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var seekable by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var sessionId by remember { mutableLongStateOf(0L) }
    var seekNotice by remember { mutableStateOf(false) }

    val player = remember {
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
    }

    fun applyPreferences(p: MediaPreferences) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(p.audioLanguage)
            .setPreferredTextLanguage(p.subtitleLanguage)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, p.subtitleLanguage == null)
            .build()
    }

    fun emitSample() {
        if (sessionId == 0L) return
        val state = player.playbackState
        if (state != Player.STATE_READY && state != Player.STATE_ENDED) return
        val d = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        progress.sample(PlaybackSample(sessionId, player.currentPosition, d, player.isCurrentMediaItemSeekable, state == Player.STATE_ENDED))
    }

    fun reveal() { overlayVisible = true; overlayRevision++ }
    fun togglePlay() { if (player.isPlaying) player.pause() else player.play(); reveal() }

    fun seekBy(delta: Long) {
        if (!player.isCurrentMediaItemSeekable) { seekNotice = true; return }
        val limit = if (player.duration != C.TIME_UNSET) player.duration else Long.MAX_VALUE
        player.seekTo((player.currentPosition + delta).coerceIn(0, limit))
        positionMs = player.currentPosition
        emitSample()
        progress.flush(FlushReason.Seek)
        reveal()
    }

    LaunchedEffect(Unit) { sessionId = progress.begin(profile, content) }

    DisposableEffect(player) {
        applyPreferences(preferences)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY || state == Player.STATE_ENDED) {
                    seekable = player.isCurrentMediaItemSeekable
                    durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                }
                if (state == Player.STATE_ENDED) { emitSample(); progress.flush(FlushReason.Lifecycle) }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (!isPlaying) progress.flush(FlushReason.Pause)
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failed = true }
        }
        player.addListener(listener)
        // Start position is passed with the media item, so the seek happens when the media is prepared and ready.
        player.setMediaItem(MediaItem.fromUri(url), startMs.coerceAtLeast(0))
        player.prepare()
        player.playWhenReady = true
        onDispose {
            player.removeListener(listener)
            progress.end()
            player.release()
        }
    }

    // Position polling drives both the timeline and the five second checkpoints (throttled by the writer).
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition
            if (player.duration != C.TIME_UNSET) durationMs = player.duration
            emitSample()
            delay(TICK_MS)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause(); progress.flush(FlushReason.Lifecycle) }

    // Overlay hides after a short delay while playing; while paused it stays so the state is visible.
    LaunchedEffect(overlayVisible, overlayRevision, playing) {
        if (overlayVisible && playing) { delay(OVERLAY_MS); overlayVisible = false }
    }
    LaunchedEffect(seekNotice) { if (seekNotice) { delay(2_000); seekNotice = false } }

    val rootFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val firstButton = remember { FocusRequester() }
    LaunchedEffect(overlayVisible) {
        runCatching { if (overlayVisible) seekFocus.requestFocus() else rootFocus.requestFocus() }
    }

    BackHandler(enabled = overlayVisible) { overlayVisible = false }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (overlayVisible || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> { togglePlay(); true }
                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> { reveal(); true } // no invisible seek
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = player
                }
            },
        )

        if (failed) {
            BasicText(stringResource(R.string.vod_error), Modifier.align(Alignment.Center), style = AnaloTheme.typography.sectionTitle)
        } else if (buffering) {
            BasicText(stringResource(R.string.vod_buffering), Modifier.align(Alignment.Center), style = AnaloTheme.typography.sectionTitle)
        }

        if (overlayVisible) {
            var focusedIcon by remember { mutableStateOf<PlayerIcon?>(null) }
            fun focusChanged(icon: PlayerIcon, focused: Boolean) {
                if (focused) { focusedIcon = icon; reveal() } else if (focusedIcon == icon) focusedIcon = null
            }
            val audioLabel = stringResource(R.string.vod_audio, languageLabel(preferences.audioLanguage, true))
            val subtitlesLabel = stringResource(R.string.vod_subtitles, languageLabel(preferences.subtitleLanguage, false))
            val playLabel = stringResource(if (playing) R.string.vod_pause else R.string.vod_play)
            val back10 = stringResource(R.string.vod_back_10)
            val forward10 = stringResource(R.string.vod_forward_10)
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    // Strong scrim so text stays readable over bright video (DESIGN.md contrast).
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000), Color(0xF2000000))))
                    .padding(horizontal = 48.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SeekBar(
                    positionMs, durationMs, seekable,
                    Modifier.focusRequester(seekFocus).focusProperties { down = firstButton },
                    onSeek = ::seekBy,
                    onToggle = ::togglePlay,
                )
                if (seekNotice || !seekable) BasicText(stringResource(R.string.vod_not_seekable), style = AnaloTheme.typography.metadata)
                Box(Modifier.fillMaxWidth()) {
                    Row(Modifier.align(Alignment.CenterStart).focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerIconButton(if (playing) PlayerIcon.Pause else PlayerIcon.Play, playLabel, ::togglePlay, { focusChanged(PlayerIcon.Play, it) }, Modifier.focusRequester(firstButton))
                        PlayerIconButton(PlayerIcon.Back10, back10, { seekBy(-SEEK_STEP_MS) }, { focusChanged(PlayerIcon.Back10, it) })
                        PlayerIconButton(PlayerIcon.Forward10, forward10, { seekBy(SEEK_STEP_MS) }, { focusChanged(PlayerIcon.Forward10, it) })
                    }
                    BasicText(
                        title,
                        Modifier.align(Alignment.Center).padding(horizontal = 280.dp),
                        style = AnaloTheme.typography.sectionTitle.copy(textAlign = TextAlign.Center),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.align(Alignment.CenterEnd).focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerIconButton(PlayerIcon.Subtitles, subtitlesLabel, {
                            preferences = preferences.copy(subtitleLanguage = LanguageOptions.next(preferences.subtitleLanguage))
                            applyPreferences(preferences); onPreferencesChanged(preferences); reveal()
                        }, { focusChanged(PlayerIcon.Subtitles, it) })
                        PlayerIconButton(PlayerIcon.Audio, audioLabel, {
                            // An explicit choice: saved for this profile only.
                            preferences = preferences.copy(audioLanguage = LanguageOptions.next(preferences.audioLanguage))
                            applyPreferences(preferences); onPreferencesChanged(preferences); reveal()
                        }, { focusChanged(PlayerIcon.Audio, it) })
                    }
                }
                // The label (name and current value) is only shown for the focused icon; the line is always reserved.
                BasicText(
                    when (focusedIcon) {
                        PlayerIcon.Play, PlayerIcon.Pause -> playLabel
                        PlayerIcon.Back10 -> back10
                        PlayerIcon.Forward10 -> forward10
                        PlayerIcon.Subtitles -> subtitlesLabel
                        PlayerIcon.Audio -> audioLabel
                        null -> ""
                    },
                    Modifier.fillMaxWidth().height(28.dp),
                    style = AnaloTheme.typography.body.copy(textAlign = TextAlign.Center),
                    maxLines = 1,
                )
            }
        }
    }
}


@Composable
private fun languageLabel(code: String?, audio: Boolean): String = when {
    code != null -> {
        val ui = LocalLocale.current.platformLocale
        Locale(code).getDisplayLanguage(ui).replaceFirstChar { it.titlecase(ui) }
    }
    audio -> stringResource(R.string.vod_default)
    else -> stringResource(R.string.vod_off)
}

/**
 * Thin timeline with elapsed and total time at its ends. It grows while focused, which is also its focus cue.
 * Left/Right seek only while it is focused; OK toggles play/pause.
 */
@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    seekable: Boolean,
    modifier: Modifier,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val barHeight = if (focused) 10.dp else 4.dp
    val description = stringResource(R.string.vod_seek_bar)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BasicText(formatClock(positionMs), style = AnaloTheme.typography.metadata)
        Box(
            modifier
                .weight(1f)
                .height(24.dp)
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> { onSeek(-SEEK_STEP_MS); true }
                        Key.DirectionRight -> { onSeek(SEEK_STEP_MS); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onToggle(); true }
                        else -> false
                    }
                }
                .focusable(interactionSource = source)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.CenterStart,
        ) {
            val shape = RoundedCornerShape(barHeight / 2)
            Box(Modifier.fillMaxWidth().height(barHeight).background(c.surfaceElevated, shape))
            Box(Modifier.fillMaxWidth(fraction).height(barHeight).background(if (!seekable) c.textMuted else if (focused) c.focusRing else c.accent, shape))
        }
        BasicText(if (durationMs > 0) formatClock(durationMs) else "", style = AnaloTheme.typography.metadata)
    }
}
