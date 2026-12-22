package app.analo.domain.layout

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.MovieCategory
import app.analo.domain.catalog.SeriesCategory

/** Which part of the catalog a [Section] organizes. */
enum class CatalogKind { Live, Movies, Series }

/**
 * One household-wide organization of a catalog section: what is hidden, and in which order things appear.
 * Everything here is an overlay on the source catalog, so a source refresh never loses it: unknown ids are ignored,
 * and content that is not mentioned keeps the source order and is appended after what the user arranged.
 */
data class Section(
    val hiddenCategories: Set<CategoryId> = emptySet(),
    val hiddenItems: Set<ContentId> = emptySet(),
    val categoryOrder: List<CategoryId> = emptyList(),
    val itemOrder: Map<CategoryId, List<ContentId>> = emptyMap(),
) {
    val isEmpty: Boolean get() = hiddenCategories.isEmpty() && hiddenItems.isEmpty() && categoryOrder.isEmpty() && itemOrder.isEmpty()
}

/**
 * The household's catalog layout (docs/ARCHITECTURE.md, "Catalog organization"). It is global, not per profile, and it
 * applies before any parental policy: a hidden item is hidden for every profile, including the administrator's own
 * views, and it can therefore never be allowed to a profile. Only the administrator edits it.
 *
 * [numbers] re-numbers live channels (so the family can match the national numbers they know). Numbers are kept
 * unique by [assignNumber], which swaps with the current owner instead of creating duplicates.
 */
data class CatalogLayout(
    val live: Section = Section(),
    val movies: Section = Section(),
    val series: Section = Section(),
    val numbers: Map<ContentId, Int> = emptyMap(),
) {
    val isEmpty: Boolean get() = live.isEmpty && movies.isEmpty && series.isEmpty && numbers.isEmpty()

    fun section(kind: CatalogKind): Section = when (kind) {
        CatalogKind.Live -> live
        CatalogKind.Movies -> movies
        CatalogKind.Series -> series
    }

    fun with(kind: CatalogKind, section: Section): CatalogLayout = when (kind) {
        CatalogKind.Live -> copy(live = section)
        CatalogKind.Movies -> copy(movies = section)
        CatalogKind.Series -> copy(series = section)
    }

    // ---- applying --------------------------------------------------------------------------------------------------

    fun applyLive(categories: List<Category>): List<Category> =
        arrange(
            categories, live, { it.id }, { it.channels }, { c, items -> c.copy(channels = items) }, { it.id },
        ).map { c -> c.copy(channels = c.channels.map { ch -> numbers[ch.id]?.let { ch.copy(number = it) } ?: ch }) }

    fun applyMovies(categories: List<MovieCategory>): List<MovieCategory> =
        arrange(categories, movies, { it.id }, { it.movies }, { c, items -> c.copy(movies = items) }, { it.id })

    fun applySeries(categories: List<SeriesCategory>): List<SeriesCategory> =
        arrange(categories, series, { it.id }, { it.series }, { c, items -> c.copy(series = items) }, { it.id })

    private fun <C, I> arrange(
        categories: List<C>,
        section: Section,
        categoryId: (C) -> CategoryId,
        items: (C) -> List<I>,
        withItems: (C, List<I>) -> C,
        itemId: (I) -> ContentId,
    ): List<C> {
        val visible = categories.filter { categoryId(it) !in section.hiddenCategories }
        val ordered = ordered(visible, section.categoryOrder) { categoryId(it) }
        return ordered.map { c ->
            val shown = items(c).filter { itemId(it) !in section.hiddenItems }
            withItems(c, ordered(shown, section.itemOrder[categoryId(c)].orEmpty()) { itemId(it) })
        }
    }

    // ---- editing ---------------------------------------------------------------------------------------------------

    /** Hides or shows a whole category. Items keep their own state, so showing it again restores what was there. */
    fun setCategoryHidden(kind: CatalogKind, id: CategoryId, hidden: Boolean): CatalogLayout {
        val s = section(kind)
        return with(kind, s.copy(hiddenCategories = if (hidden) s.hiddenCategories + id else s.hiddenCategories - id))
    }

    fun setItemsHidden(kind: CatalogKind, ids: Collection<ContentId>, hidden: Boolean): CatalogLayout {
        val s = section(kind)
        return with(kind, s.copy(hiddenItems = if (hidden) s.hiddenItems + ids else s.hiddenItems - ids.toSet()))
    }

    /**
     * Hides or shows every item of a category, and the category itself with them (a category with every item hidden is
     * pointless to keep, and one with items shown must be visible).
     */
    fun setAllHidden(kind: CatalogKind, category: CategoryId, items: Collection<ContentId>, hidden: Boolean): CatalogLayout =
        setItemsHidden(kind, items, hidden).setCategoryHidden(kind, category, hidden)

    /** Stores the full category order as arranged on screen. */
    fun withCategoryOrder(kind: CatalogKind, order: List<CategoryId>): CatalogLayout =
        with(kind, section(kind).copy(categoryOrder = order.distinct()))

    fun withItemOrder(kind: CatalogKind, category: CategoryId, order: List<ContentId>): CatalogLayout {
        val s = section(kind)
        return with(kind, s.copy(itemOrder = s.itemOrder + (category to order.distinct())))
    }

    /** Forgets the arrangement of one category (order only), or of the whole section when [category] is null. */
    fun resetOrder(kind: CatalogKind, category: CategoryId?): CatalogLayout {
        val s = section(kind)
        return with(
            kind,
            if (category == null) s.copy(categoryOrder = emptyList(), itemOrder = emptyMap())
            else s.copy(itemOrder = s.itemOrder - category),
        )
    }

    fun resetNumbers(ids: Collection<ContentId>? = null): CatalogLayout =
        copy(numbers = if (ids == null) emptyMap() else numbers - ids.toSet())

    /**
     * Gives [id] the number [wanted]. If another channel of [channels] currently shows that number, the two swap, so
     * numbers stay unique; the result says which channel it swapped with, if any. Returns null when [wanted] is not a
     * valid number or [id] is not in [channels].
     */
    fun assignNumber(channels: List<Channel>, id: ContentId, wanted: Int): NumberChange? {
        if (wanted !in MIN_NUMBER..MAX_NUMBER) return null
        val mine = channels.firstOrNull { it.id == id } ?: return null
        val current = effectiveNumber(mine)
        if (current == wanted) return NumberChange(this, null)
        val owner = channels.firstOrNull { it.id != id && effectiveNumber(it) == wanted }
        var next = numbers + (id to wanted)
        if (owner != null) {
            // The previous owner takes my old number; a channel without a number simply loses its own.
            next = if (current != null) next + (owner.id to current) else next - owner.id
        }
        return NumberChange(copy(numbers = next), owner?.id)
    }

    fun effectiveNumber(channel: Channel): Int? = numbers[channel.id] ?: channel.number

    /** Channels of [category] sorted by their effective number; those without a number keep their place at the end. */
    fun sortedByNumber(channels: List<Channel>): List<ContentId> =
        channels.withIndex().sortedWith(compareBy({ effectiveNumber(it.value) ?: Int.MAX_VALUE }, { it.index })).map { it.value.id }

    data class NumberChange(val layout: CatalogLayout, val swappedWith: ContentId?)

    companion object {
        const val MIN_NUMBER = 1
        const val MAX_NUMBER = 9_999

        /** Listed ids first in the listed order; everything else after, in its original order. */
        private fun <T> ordered(items: List<T>, order: List<*>, id: (T) -> Any): List<T> {
            if (order.isEmpty()) return items
            val rank = HashMap<Any, Int>(order.size * 2)
            order.forEachIndexed { i, v -> if (v != null) rank.putIfAbsent(v, i) }
            val listed = items.filter { id(it) in rank }.sortedBy { rank.getValue(id(it)) }
            return listed + items.filter { id(it) !in rank }
        }
    }
}
