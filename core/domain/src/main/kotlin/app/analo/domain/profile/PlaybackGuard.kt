package app.analo.domain.profile

import app.analo.domain.catalog.ContentId

/** Outcome of re-checking authorization for something that is already playing. */
enum class PlaybackCheck { Allowed, Stop }

/**
 * Live policy recheck: authorization is evaluated again whenever the policy or profile changes, not only when
 * playback starts. If the administrator hides an item that is currently playing, playback must stop.
 */
object PlaybackGuard {
    /** [Stop] when nothing is selected or the current profile may no longer access [playing]. */
    fun recheck(profile: Profile, policy: ParentalPolicy, playing: ContentId?): PlaybackCheck =
        if (playing != null && Authorization.canAccess(profile, policy, playing)) PlaybackCheck.Allowed else PlaybackCheck.Stop
}
