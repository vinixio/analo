package app.analo.android.playback

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.analo.android.analog.PlaybackStatus
import app.analo.domain.playback.ReconnectPolicy
import kotlinx.coroutines.delay

private const val SETTLE_MILLIS = 300L

/**
 * One ExoPlayer instance, never one connection per zapping candidate. [url] changes are coalesced:
 * the LaunchedEffect is cancelled by a newer value, so only the latest candidate is opened.
 *
 * A live stream has no end, so an error, an end of stream or a long stall reconnects it (see [ReconnectEffects]).
 * Leaving the app closes the connection; coming back opens it again, at the live edge.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(
    url: String?,
    onStatus: (PlaybackStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val latestStatus by rememberUpdatedState(onStatus)
    val player = remember {
        // IPTV providers commonly redirect between http and https, so cross-protocol redirects are allowed.
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build()
    }

    val reconnector = remember { Reconnector("live") }
    var foreground by remember { mutableStateOf(true) }

    fun open(stream: String) {
        // Stopping first makes the player report its states again, even if it was already loading.
        player.stop()
        player.setMediaItem(MediaItem.fromUri(stream))
        player.prepare()
        player.playWhenReady = true
    }

    fun recovering() = if (ReconnectPolicy.showsError(reconnector.attempt)) PlaybackStatus.Error else PlaybackStatus.Reconnecting

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> {
                        reconnector.buffering = true
                        reconnector.ready = false
                        latestStatus(if (reconnector.attempt == 0) PlaybackStatus.Loading else recovering())
                    }
                    Player.STATE_READY -> {
                        reconnector.buffering = false
                        reconnector.ready = true
                        latestStatus(PlaybackStatus.Playing)
                    }
                    // The provider closed the connection: for live television that is a drop, not an ending.
                    Player.STATE_ENDED -> {
                        reconnector.fail("ended")
                        latestStatus(recovering())
                    }
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                reconnector.fail(failureReason(error))
                latestStatus(recovering())
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(url) {
        reconnector.reset()
        if (url == null) {
            player.stop()
            player.clearMediaItems()
            latestStatus(PlaybackStatus.Idle)
        } else {
            latestStatus(PlaybackStatus.Loading)
            delay(SETTLE_MILLIS)
            open(url)
        }
    }

    ReconnectEffects(reconnector, enabled = foreground && url != null) { url?.let(::open) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        foreground = false
        player.stop()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!foreground) {
            foreground = true
            reconnector.reset()
            url?.let(::open)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
            }
        },
        // The screen must not sleep while a channel is on, including while it is being recovered.
        update = { it.keepScreenOn = url != null },
    )
}
