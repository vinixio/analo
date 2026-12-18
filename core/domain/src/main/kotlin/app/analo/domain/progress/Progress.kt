package app.analo.domain.progress

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ProfileId

enum class ProgressStatus { InProgress, Completed }

/** Key of one progress record. Progress is never shared between profiles. */
data class ProgressKey(val profile: ProfileId, val content: ContentId)

/**
 * Durable playback state for one profile and one piece of content (PRD F08).
 * [positionMs] is the current position; [maxPositionMs] the furthest point reached, so rewinding is supported.
 * [durationMs] is null when unknown, and an unknown duration is never interpreted as watched.
 */
data class PlaybackProgress(
    val key: ProgressKey,
    val positionMs: Long,
    val maxPositionMs: Long,
    val durationMs: Long?,
    val status: ProgressStatus,
    val lastPlayedAt: Long,
    /** Removed from Continue Watching by the user. Distinct from restarting and from deleting progress. */
    val hidden: Boolean = false,
)

/** Persistence port. Implementations must be transactional; callers serialize access per key. */
interface ProgressStore {
    fun get(key: ProgressKey): PlaybackProgress?
    fun put(progress: PlaybackProgress)
    fun listForProfile(profile: ProfileId): List<PlaybackProgress>
}

/** Thresholds proposed in PRD F08; to be tuned after device testing. */
object ProgressRules {
    const val CHECKPOINT_INTERVAL_MS = 5_000L
    const val MIN_VISIBLE_MS = 15_000L
    const val COMPLETE_FRACTION = 0.95

    fun isComplete(positionMs: Long, durationMs: Long?, ended: Boolean): Boolean {
        if (ended) return true
        if (durationMs == null || durationMs <= 0) return false
        return positionMs >= durationMs * COMPLETE_FRACTION
    }

    fun shouldShowInContinueWatching(p: PlaybackProgress): Boolean =
        !p.hidden && p.status == ProgressStatus.InProgress && p.maxPositionMs >= MIN_VISIBLE_MS
}

/** What the player should do when opening content. */
sealed interface ResumeDecision {
    data object FromStart : ResumeDecision
    data class Resume(val positionMs: Long) : ResumeDecision
}

object ResumePolicy {
    /** Completed or barely-started content starts from the beginning; otherwise the position is clamped to the duration. */
    fun decide(progress: PlaybackProgress?, durationMs: Long?): ResumeDecision {
        if (progress == null || progress.status == ProgressStatus.Completed) return ResumeDecision.FromStart
        if (progress.positionMs < ProgressRules.MIN_VISIBLE_MS) return ResumeDecision.FromStart
        val limit = durationMs ?: progress.durationMs
        val position = if (limit != null && limit > 0) progress.positionMs.coerceIn(0, limit - 1) else progress.positionMs
        return ResumeDecision.Resume(position)
    }
}
