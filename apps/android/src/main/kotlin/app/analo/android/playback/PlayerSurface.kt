package app.analo.android.playback

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.delay

private const val SETTLE_MILLIS = 300L

/**
 * One ExoPlayer instance, never one connection per zapping candidate. [url] changes are coalesced:
 * the LaunchedEffect is cancelled by a newer value, so only the latest candidate is opened.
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

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_BUFFERING -> latestStatus(PlaybackStatus.Loading)
                    Player.STATE_READY -> latestStatus(PlaybackStatus.Playing)
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) = latestStatus(PlaybackStatus.Error)
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(url) {
        if (url == null) {
            player.stop()
            player.clearMediaItems()
            latestStatus(PlaybackStatus.Idle)
        } else {
            latestStatus(PlaybackStatus.Loading)
            delay(SETTLE_MILLIS)
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (url != null) player.play() }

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
    )
}
