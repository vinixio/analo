package app.analo.domain.playback

/** When a stream drops: how long to wait before opening it again, and when to tell the viewer more about it. */
object ReconnectPolicy {
    /** Loading for this long without a picture counts as a dropped stream. */
    const val STALL_MS = 20_000L
    /** A movie or episode file may take well over half a minute to start on a slow server; restarting it only delays it. */
    const val VOD_STALL_MS = 60_000L

    /** Playing for this long after a reconnection counts as recovered, so the next drop starts over. */
    const val STABLE_MS = 30_000L

    /** Quick attempts only show a loader; after this many the viewer is told what is failing while slower attempts continue. */
    const val ATTEMPTS_BEFORE_ERROR = 3

    private val delays = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000, 30_000)

    /** Wait before reconnection number [attempt] (0 is the first). The last delay repeats, to spare the provider. */
    fun delayMs(attempt: Int): Long = delays[attempt.coerceIn(0, delays.lastIndex)]

    fun showsError(attempt: Int): Boolean = attempt >= ATTEMPTS_BEFORE_ERROR
}
