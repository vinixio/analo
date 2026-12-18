package app.analo.providers

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.ContentId

/**
 * Result of a source import. [locators] hold secret-bearing stream URLs, kept apart from the
 * catalog so UI state and diagnostics never carry them. Resolve only after an authorization check.
 */
class ImportedCatalog(
    val categories: List<Category>,
    private val locators: Map<ContentId, String>,
) {
    fun locatorFor(id: ContentId): String? = locators[id]
    override fun toString() = "ImportedCatalog(categories=${categories.size}, channels=${locators.size})"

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
