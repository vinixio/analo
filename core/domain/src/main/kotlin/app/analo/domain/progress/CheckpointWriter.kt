package app.analo.domain.progress

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ProfileId

/** One observation of the player. Carries the session it belongs to so late callbacks are ignored. */
data class PlaybackSample(
    val sessionId: Long,
    val positionMs: Long,
    val durationMs: Long?,
    val seekable: Boolean,
    val ended: Boolean = false,
)

enum class FlushReason { Pause, Seek, Exit, Lifecycle, ContentSwitch }

/**
 * Writes progress for one active playback session at a time (ARCHITECTURE.md section 6).
 * Every public method is serialized. A new [begin] closes the previous session after flushing it, so a stale
 * callback can never write into another profile or content. Live and non-seekable streams are never written, and
 * a transient zero position never overwrites a valid stored position.
 */
class CheckpointWriter(
    private val store: ProgressStore,
    private val clock: () -> Long,
) {
    private class Session(val id: Long, val key: ProgressKey, var lastWriteAt: Long?, var latest: PlaybackSample?)

    private var nextId = 1L
    private var session: Session? = null

    /** Starts a session, flushing and closing any previous one. Returns the session id the player must echo. */
    @Synchronized
    fun begin(profile: ProfileId, content: ContentId): Long {
        flushLocked(FlushReason.ContentSwitch)
        val id = nextId++
        session = Session(id, ProgressKey(profile, content), lastWriteAt = null, latest = null)
        return id
    }

    /** Periodic sample: writes at most once per checkpoint interval. */
    @Synchronized
    fun onSample(sample: PlaybackSample) {
        val s = session?.takeIf { it.id == sample.sessionId } ?: return
        s.latest = sample
        val last = s.lastWriteAt
        if (last == null || clock() - last >= ProgressRules.CHECKPOINT_INTERVAL_MS) write(s, sample)
    }

    /** Immediate write of the latest valid sample (pause, seek, exit, lifecycle). */
    @Synchronized
    fun flush(reason: FlushReason) = flushLocked(reason)

    /** Flushes and closes the session. */
    @Synchronized
    fun end() {
        flushLocked(FlushReason.Exit)
        session = null
    }

    private fun flushLocked(@Suppress("UNUSED_PARAMETER") reason: FlushReason) {
        val s = session ?: return
        val sample = s.latest ?: return
        write(s, sample)
    }

    private fun write(s: Session, sample: PlaybackSample) {
        s.lastWriteAt = clock()
        if (!sample.seekable) return
        val existing = store.get(s.key)
        // A transient zero (player reset, buffering) must not erase a valid position.
        if (sample.positionMs <= 0 && existing != null && existing.positionMs > 0) return
        val position = sample.positionMs.coerceAtLeast(0)
        val duration = sample.durationMs?.takeIf { it > 0 } ?: existing?.durationMs
        val complete = ProgressRules.isComplete(position, duration, sample.ended)
        store.put(
            PlaybackProgress(
                key = s.key,
                positionMs = if (complete) 0 else position,
                maxPositionMs = maxOf(position, existing?.maxPositionMs ?: 0),
                durationMs = duration,
                status = if (complete) ProgressStatus.Completed else ProgressStatus.InProgress,
                lastPlayedAt = clock(),
                hidden = false,
            ),
        )
    }
}
