package app.analo.domain.profile

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.ContentId

@JvmInline
value class ProfileId(val value: String)

enum class ProfileRole { Administrator, Standard, Guest, Child }

/** Where the app opens for a profile. A presentation preference set by the administrator; it never grants access. */
enum class StartScreen { Live, Movies, Series }

data class Profile(
    val id: ProfileId,
    val name: String,
    val role: ProfileRole,
    val avatar: Int = 0,
    val startScreen: StartScreen = StartScreen.Live,
) {
    /** Roles that are default-deny: only explicitly allowed content is visible (PRD F06). */
    val isRestricted: Boolean get() = role == ProfileRole.Child || role == ProfileRole.Guest
}

/** Explicit allow/deny lists for one profile. Deny overrides allow. */
data class ParentalPolicy(
    val allowed: Set<ContentId> = emptySet(),
    val denied: Set<ContentId> = emptySet(),
)

/**
 * Central authorization. Presentation mode never reaches this class: only role and policy decide.
 * Every discovery path and the player must call it (ARCHITECTURE.md section 7).
 */
object Authorization {
    fun canAccess(profile: Profile, policy: ParentalPolicy, id: ContentId): Boolean = when {
        id in policy.denied -> false
        profile.isRestricted -> id in policy.allowed
        else -> true
    }

    /** Removes unauthorized channels, and categories left empty so names and counts do not leak. */
    fun filter(profile: Profile, policy: ParentalPolicy, categories: List<Category>): List<Category> =
        categories.mapNotNull { category ->
            val visible = category.channels.filter { canAccess(profile, policy, it.id) }
            if (visible.isEmpty()) null else category.copy(channels = visible)
        }
}

/** Same rules as [Authorization.filter], for movies. Empty categories are dropped so names and counts do not leak. */
fun Authorization.filterMovies(
    profile: Profile,
    policy: ParentalPolicy,
    categories: List<app.analo.domain.catalog.MovieCategory>,
): List<app.analo.domain.catalog.MovieCategory> =
    categories.mapNotNull { category ->
        val visible = category.movies.filter { canAccess(profile, policy, it.id) }
        if (visible.isEmpty()) null else category.copy(movies = visible)
    }

/** Same rules as [Authorization.filter], for series. Empty categories are dropped so names and counts do not leak. */
fun Authorization.filterSeries(
    profile: Profile,
    policy: ParentalPolicy,
    categories: List<app.analo.domain.catalog.SeriesCategory>,
): List<app.analo.domain.catalog.SeriesCategory> =
    categories.mapNotNull { category ->
        val visible = category.series.filter { canAccess(profile, policy, it.id) }
        if (visible.isEmpty()) null else category.copy(series = visible)
    }

/** Episodes inherit the decision of their series: an episode id is never authorized on its own. */
fun Authorization.canAccessEpisode(profile: Profile, policy: ParentalPolicy, seriesId: ContentId): Boolean =
    canAccess(profile, policy, seriesId)
