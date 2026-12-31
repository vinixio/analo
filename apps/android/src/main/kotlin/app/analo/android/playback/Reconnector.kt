package app.analo.android.playback

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import app.analo.domain.playback.ReconnectPolicy
import kotlinx.coroutines.delay

private const val LOG_TAG = "AnaloPlayback"

/** What a player has to remember to get a dropped stream back. The player reports, [ReconnectEffects] acts. */
internal class Reconnector(
    /** "live" or "vod": all a log line says about what is playing, so that it never carries a title or an address. */
    private val kind: String,
) {
    val stallMs: Long = if (kind == "vod") ReconnectPolicy.VOD_STALL_MS else ReconnectPolicy.STALL_MS
    private var openedAt = SystemClock.elapsedRealtime()

    private fun log(event: String) {
        Log.i(LOG_TAG, "$kind $event after ${SystemClock.elapsedRealtime() - openedAt} ms, attempt $attempt")
    }

    var attempt by mutableIntStateOf(0)
        private set
    var failed by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
    private var readyState by mutableStateOf(false)
    var ready: Boolean
        get() = readyState
        set(value) {
            if (value && !readyState) log("ready")
            readyState = value
            // It is playing: a retry still waiting its turn would only cut it off.
            if (value) failed = false
        }

    /** Counts openings, so the stall timer restarts with each one. */
    var opens by mutableIntStateOf(0)
        private set

    /** [reason] must be a fixed word or an error code: never an exception message, which may carry the address. */
    fun fail(reason: String) {
        log("failed ($reason)")
        buffering = false
        ready = false
        failed = true
    }

    /** A different stream, or the same one opened afresh: forget what happened before. */
    fun reset() {
        attempt = 0
        failed = false
        buffering = false
        ready = false
        opens++
        openedAt = SystemClock.elapsedRealtime()
        log("opening")
    }

    fun retrying() {
        attempt++
        failed = false
        opens++
        openedAt = SystemClock.elapsedRealtime()
        log("reopening")
    }

    fun recovered() { attempt = 0 }
}

/** What went wrong, safe to log: the error code, the kind of cause and the HTTP status when there is one. */
@OptIn(UnstableApi::class)
internal fun failureReason(error: PlaybackException): String = listOfNotNull(
    error.errorCodeName,
    error.cause?.javaClass?.simpleName,
    (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode?.let { "HTTP $it" },
).joinToString(", ")

/** Calls [reopen] after a failure or a long stall, with growing waits, while [enabled]. */
@Composable
internal fun ReconnectEffects(reconnector: Reconnector, enabled: Boolean, reopen: () -> Unit) {
    val latestReopen by rememberUpdatedState(reopen)
    LaunchedEffect(reconnector.failed, enabled) {
        if (reconnector.failed && enabled) {
            delay(ReconnectPolicy.delayMs(reconnector.attempt))
            reconnector.retrying()
            latestReopen()
        }
    }
    LaunchedEffect(reconnector.buffering, reconnector.opens, enabled) {
        if (reconnector.buffering && enabled) {
            delay(reconnector.stallMs)
            reconnector.fail("stall")
        }
    }
    LaunchedEffect(reconnector.ready, reconnector.opens) {
        if (reconnector.ready) {
            delay(ReconnectPolicy.STABLE_MS)
            reconnector.recovered()
        }
    }
}
