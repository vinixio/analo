package app.analo.domain.catalog

/** Stable local identity of a piece of content. Never derived from a stream URL. */
@JvmInline
value class ContentId(val value: String)

@JvmInline
value class CategoryId(val value: String)

/** A live channel as seen by presentation logic. Contains no secret-bearing locator. */
data class Channel(
    val id: ContentId,
    val number: Int?,
    val name: String,
    /** Identifier of the channel in the source's XMLTV guide (`epg_channel_id` / `tvg-id`), when it has one. */
    val epgId: String? = null,
    /** Station logo (http/https URL) when the source provides one; the guide falls back to the name without it. */
    val logo: String? = null,
)

/** A curated category and its channels, already ordered and already filtered for the active profile. */
data class Category(
    val id: CategoryId,
    val name: String,
    val channels: List<Channel>,
)

/** A movie (VOD item). Contains no secret-bearing locator. [durationMs] is null when the source does not say. */
data class Movie(
    val id: ContentId,
    val title: String,
    val durationMs: Long?,
    val year: Int? = null,
    /** Poster URL from the authorized source, or null. Carries no credentials; only http(s) is accepted by the parser. */
    val artwork: String? = null,
)

data class MovieCategory(
    val id: CategoryId,
    val name: String,
    val movies: List<Movie>,
)

/** A series as listed in a category. Episodes are loaded on demand, so the list carries no episode data. */
data class Series(
    val id: ContentId,
    val title: String,
    val year: Int? = null,
    /** Poster URL from the authorized source, or null. Carries no credentials; only http(s) is accepted by the parser. */
    val artwork: String? = null,
)

data class SeriesCategory(
    val id: CategoryId,
    val name: String,
    val series: List<Series>,
)

/** One episode. [seriesId] ties it to its series, which alone decides authorization. No locator here. */
data class Episode(
    val id: ContentId,
    val seriesId: ContentId,
    val seasonNumber: Int,
    val number: Int,
    val title: String,
    val durationMs: Long?,
    /** Still image of the episode, when the source provides one. */
    val artwork: String? = null,
    val plot: String? = null,
)

data class Season(val number: Int, val episodes: List<Episode>)

/** Seasons and episodes of one series, already sorted by season then episode number. */
data class SeriesDetail(val series: Series, val seasons: List<Season>, val info: MediaInfo = MediaInfo.Empty) {
    val episodes: List<Episode> get() = seasons.flatMap { it.episodes }
}
