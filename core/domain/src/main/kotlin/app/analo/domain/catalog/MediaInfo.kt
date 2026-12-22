package app.analo.domain.catalog

/**
 * Optional descriptive metadata of a movie or series, fetched from the source only when its detail page opens.
 * Every field may be missing; consumers must hide what is absent. Contains no secret-bearing locator.
 */
data class MediaInfo(
    val plot: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val genre: String? = null,
    val country: String? = null,
    val releaseDate: String? = null,
    val durationMs: Long? = null,
    /** Rating on a 0..10 scale. */
    val rating: Double? = null,
    val backdrops: List<String> = emptyList(),
    val cover: String? = null,
) {
    val isEmpty: Boolean get() = this == Empty

    companion object {
        val Empty = MediaInfo()
        const val MAX_BACKDROPS = 5
        const val MAX_TEXT = 4_000
    }
}
