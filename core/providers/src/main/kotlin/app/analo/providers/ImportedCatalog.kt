package app.analo.providers

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.MovieCategory
import app.analo.domain.catalog.SeriesCategory
import app.analo.domain.catalog.SeriesDetail

/**
 * Result of a source import. [locators] hold secret-bearing stream URLs, kept apart from the
 * catalog so UI state and diagnostics never carry them. Resolve only after an authorization check.
 */
class ImportedCatalog(
    val categories: List<Category>,
    private val locators: Map<ContentId, String>,
    val movies: List<MovieCategory> = emptyList(),
    val series: List<SeriesCategory> = emptyList(),
    /** Episodes already known without a network call (fixtures); real sources load them on demand. */
    val seriesDetails: Map<app.analo.domain.catalog.ContentId, SeriesDetail> = emptyMap(),
    /** Set when the source failed to deliver that section: an empty list then means "unknown", not "none". */
    val moviesError: String? = null,
    val seriesError: String? = null,
) {
    /** True when a failed section has something in [previous] that this import would lose. */
    fun loses(previous: ImportedCatalog?): Boolean = previous != null &&
        ((moviesError != null && previous.movies.isNotEmpty()) || (seriesError != null && previous.series.isNotEmpty()))

    /** This import, with the sections the source failed to deliver taken from [previous]. */
    fun keepingFrom(previous: ImportedCatalog?): ImportedCatalog {
        if (previous == null || !loses(previous)) return this
        val keepMovies = moviesError != null
        val movieIds = if (keepMovies) previous.movies.flatMap { c -> c.movies.map { it.id } } else emptyList()
        return ImportedCatalog(
            categories,
            locators + movieIds.mapNotNull { id -> previous.locators[id]?.let { id to it } },
            if (keepMovies) previous.movies else movies,
            if (seriesError != null) previous.series else series,
            seriesDetails,
            moviesError,
            seriesError,
        )
    }

    fun locatorFor(id: ContentId): String? = locators[id]

    /** True when nothing a viewer can see or play differs. */
    fun sameContentAs(other: ImportedCatalog): Boolean = categories == other.categories && movies == other.movies &&
        series == other.series && seriesDetails == other.seriesDetails && locators == other.locators
    override fun toString() = "ImportedCatalog(categories=${categories.size}, locators=${locators.size}, movieCategories=${movies.size}, seriesCategories=${series.size})"

    companion object { val Empty = ImportedCatalog(emptyList(), emptyMap()) }
}

fun interface HttpFetcher {
    /** Returns the response body; throws [HttpStatusException] for non-2xx and IOException for network errors. */
    suspend fun get(url: String): String
}

class HttpStatusException(val code: Int) : Exception("HTTP $code")

enum class ImportFailureReason { InvalidConfig, Network, Unauthorized, Malformed, Empty }

class ImportFailure(val reason: ImportFailureReason, cause: Throwable? = null) :
    Exception(reason.name, cause)
