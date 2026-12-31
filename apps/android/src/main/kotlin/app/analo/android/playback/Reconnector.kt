package app.analo.android.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.analo.domain.playback.ReconnectPolicy
import kotlinx.coroutines.delay

/** What a player has to remember to get a dropped stream back. The player reports, [ReconnectEffects] acts. */
internal class Reconnector {
    var attempt by mutableIntStateOf(0)
        private set
    var failed by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
    var ready by mutableStateOf(false)

    /** Counts openings, so the stall timer restarts with each one. */
    var opens by mutableIntStateOf(0)
        private set

    fun fail() {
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
    }

    fun retrying() {
        attempt++
        failed = false
        opens++
    }

    fun recovered() { attempt = 0 }
}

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
            delay(ReconnectPolicy.STALL_MS)
            reconnector.fail()
        }
    }
    LaunchedEffect(reconnector.ready, reconnector.opens) {
        if (reconnector.ready) {
            delay(ReconnectPolicy.STABLE_MS)
            reconnector.recovered()
        }
    }
}
