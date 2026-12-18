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
)

data class MovieCategory(
    val id: CategoryId,
    val name: String,
    val movies: List<Movie>,
)
