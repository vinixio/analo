package app.analo.domain.progress

import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.SeriesDetail
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile

/**
 * The single Continue Watching card of a series (PRD F08).
 * [episode] is what the card plays; [progress] is its saved progress, or null when it is the next unwatched episode.
 * [anchor] is the episode record that produced the card; removing the card hides that record.
 */
data class SeriesContinueCard(
    val detail: SeriesDetail,
    val episode: Episode,
    val progress: PlaybackProgress?,
    val anchor: ContentId,
    val lastPlayedAt: Long,
)

object SeriesContinueWatching {
    /** A record counts only when it says something: finished, or watched long enough to be visible. */
    private fun meaningful(p: PlaybackProgress) =
        p.status == ProgressStatus.Completed || p.maxPositionMs >= ProgressRules.MIN_VISIBLE_MS

    /**
     * Picks the card for one series from the profile's per-episode progress, or null when there is nothing to continue.
     * The most recently played meaningful episode decides: in progress -> that episode; completed -> the next episode in
     * order that is not completed (null when the series is finished). A hidden anchor hides the whole card.
     */
    fun pick(detail: SeriesDetail, progress: Map<ContentId, PlaybackProgress>): SeriesContinueCard? {
        val episodes = detail.episodes
        val byId = episodes.associateBy { it.id }
        val latest = progress.values
            .filter { it.key.content in byId && meaningful(it) }
            .maxByOrNull { it.lastPlayedAt } ?: return null
        if (latest.hidden) return null
        val current = byId.getValue(latest.key.content)
        if (latest.status == ProgressStatus.InProgress) {
            return SeriesContinueCard(detail, current, latest, latest.key.content, latest.lastPlayedAt)
        }
        val next = episodes.drop(episodes.indexOf(current) + 1)
            .firstOrNull { progress[it.id]?.status != ProgressStatus.Completed } ?: return null
        return SeriesContinueCard(detail, next, progress[next.id]?.takeIf { it.status == ProgressStatus.InProgress }, latest.key.content, latest.lastPlayedAt)
    }

    /** One card per authorized series, most recent first. */
    fun cards(
        details: Collection<SeriesDetail>,
        progress: List<PlaybackProgress>,
        profile: Profile,
        policy: ParentalPolicy,
    ): List<SeriesContinueCard> {
        val byContent = progress.associateBy { it.key.content }
        return details
            .filter { Authorization.canAccess(profile, policy, it.series.id) }
            .mapNotNull { pick(it, byContent) }
            .sortedByDescending { it.lastPlayedAt }
    }
}
