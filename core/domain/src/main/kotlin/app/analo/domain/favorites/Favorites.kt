package app.analo.domain.favorites

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId

/**
 * One profile's favorites (PRD F04): channels, movies and series by stable [ContentId], newest first.
 *
 * A favorite is only a preference. It never grants access: every read goes through [Authorization], so an item
 * that becomes hidden or denied disappears from every surface without being deleted (and returns if re-allowed).
 */
data class Favorites(val ids: List<ContentId> = emptyList()) {
    operator fun contains(id: ContentId): Boolean = id in ids

    /** Adds [id] as the newest favorite, or removes it when present. Bounded by [MAX_FAVORITES]. */
    fun toggle(id: ContentId): Favorites =
        if (id in ids) Favorites(ids.filter { it != id })
        else Favorites((listOf(id) + ids).take(MAX_FAVORITES))

    /**
     * The [candidates] that are favorites AND authorized for the profile, newest favorite first, without duplicates.
     * Default-deny: restricted profiles only ever see explicitly allowed items.
     */
    fun <T> select(profile: Profile, policy: ParentalPolicy, candidates: Collection<T>, idOf: (T) -> ContentId): List<T> {
        val byId = LinkedHashMap<ContentId, T>()
        candidates.forEach { c -> byId.putIfAbsent(idOf(c), c) }
        return ids.mapNotNull { id -> byId[id]?.takeIf { Authorization.canAccess(profile, policy, id) } }
    }

    /**
     * The virtual live "Favorites" category, or null when it would be empty (it then does not exist at all).
     * Channels keep catalog order so the channel numbering stays predictable; duplicates across categories collapse.
     */
    fun channelCategory(profile: Profile, policy: ParentalPolicy, categories: List<Category>): Category? {
        val set = ids.toSet()
        val seen = HashSet<ContentId>()
        val channels = categories.flatMap { it.channels }
            .filter { it.id in set && Authorization.canAccess(profile, policy, it.id) && seen.add(it.id) }
        // The category name is a placeholder: the UI shows the localized label for [FAVORITES_CATEGORY].
        return if (channels.isEmpty()) null else Category(FAVORITES_CATEGORY, "Favorites", channels)
    }

    companion object {
        const val MAX_FAVORITES = 500
        val FAVORITES_CATEGORY = CategoryId("analo:favorites")
    }
}

/** Persistence port. Implementations key strictly by profile so favorites never leak between profiles. */
interface FavoritesStore {
    fun load(profile: ProfileId): Favorites
    fun save(profile: ProfileId, favorites: Favorites)
}
