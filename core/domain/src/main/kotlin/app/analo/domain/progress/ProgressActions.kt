package app.analo.domain.progress

import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile

/** Explicit user actions. Only these may reset or clear progress (PRD F08). */
class ProgressActions(private val store: ProgressStore, private val clock: () -> Long) {
    /** Start over: position back to zero, still resumable later. Does not touch other profiles. */
    @Synchronized
    fun startOver(key: ProgressKey) {
        val e = store.get(key) ?: return
        store.put(e.copy(positionMs = 0, maxPositionMs = 0, status = ProgressStatus.InProgress, lastPlayedAt = clock(), hidden = false))
    }

    @Synchronized
    fun markWatched(key: ProgressKey) {
        val e = store.get(key)
        store.put(
            (e ?: PlaybackProgress(key, 0, 0, null, ProgressStatus.Completed, clock()))
                .copy(positionMs = 0, status = ProgressStatus.Completed, lastPlayedAt = clock()),
        )
    }

    @Synchronized
    fun markUnwatched(key: ProgressKey) {
        val e = store.get(key) ?: return
        store.put(e.copy(positionMs = 0, maxPositionMs = 0, status = ProgressStatus.InProgress, lastPlayedAt = clock()))
    }

    /** Removes the card from Continue Watching while keeping the saved position. */
    @Synchronized
    fun removeFromContinueWatching(key: ProgressKey) {
        val e = store.get(key) ?: return
        store.put(e.copy(hidden = true))
    }
}

object ContinueWatching {
    /** Most recent first, only visible entries the profile is still authorized to see. */
    fun list(store: ProgressStore, profile: Profile, policy: ParentalPolicy): List<PlaybackProgress> =
        store.listForProfile(profile.id)
            .filter { ProgressRules.shouldShowInContinueWatching(it) }
            .filter { Authorization.canAccess(profile, policy, it.key.content) }
            .sortedByDescending { it.lastPlayedAt }
}
