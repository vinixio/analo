package app.analo.domain.analog

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId

/** Semantic remote actions, independent of Android key codes (INTERACTION.md section 9). */
enum class AnalogAction { PreviousChannel, NextChannel, PreviousCategory, NextCategory }

/**
 * Immutable analog-mode navigation state (PRD F03, INTERACTION.md section 2).
 *
 * [categories] must already be filtered to what the active profile is authorized to see; this
 * type never grants access. Categories without channels are skipped during navigation.
 */
data class AnalogState(
    val categories: List<Category>,
    val categoryId: CategoryId?,
    val channelId: ContentId?,
    val lastChannelByCategory: Map<CategoryId, ContentId> = emptyMap(),
    val wraparound: Boolean = true,
    /** The channel watched before the current one, for "previous channel". Never persisted. */
    val previousChannelId: ContentId? = null,
) {
    private val eligible: List<Category> get() = categories.filter { it.channels.isNotEmpty() }

    val currentCategory: Category? get() = eligible.firstOrNull { it.id == categoryId }

    val currentChannel: Channel? get() = currentCategory?.channels?.firstOrNull { it.id == channelId }

    fun reduce(action: AnalogAction): AnalogState = when (action) {
        AnalogAction.NextChannel -> moveChannel(+1)
        AnalogAction.PreviousChannel -> moveChannel(-1)
        AnalogAction.NextCategory -> moveCategory(+1)
        AnalogAction.PreviousCategory -> moveCategory(-1)
    }

    private fun moveChannel(step: Int): AnalogState {
        val category = currentCategory ?: return normalized().takeIf { it != this } ?: this
        val index = category.channels.indexOfFirst { it.id == channelId }
        val target = step(index.takeIf { it >= 0 } ?: 0, step, category.channels.size) ?: return this
        return select(category, category.channels[target].id)
    }

    private fun moveCategory(step: Int): AnalogState {
        val list = eligible
        if (list.isEmpty()) return this
        val index = list.indexOfFirst { it.id == categoryId }
        val target = step(index.takeIf { it >= 0 } ?: 0, step, list.size) ?: return this
        val category = list[target]
        val remembered = lastChannelByCategory[category.id]
            ?.takeIf { id -> category.channels.any { it.id == id } }
        return select(category, remembered ?: category.channels.first().id)
    }

    /** Recomputes a valid selection, e.g. after the authorized catalog changed. */
    fun normalized(): AnalogState {
        val category = currentCategory ?: eligible.firstOrNull() ?: return copy(categoryId = null, channelId = null)
        val channel = category.channels.firstOrNull { it.id == channelId }
            ?: lastChannelByCategory[category.id]?.let { id -> category.channels.firstOrNull { it.id == id } }
            ?: category.channels.first()
        return select(category, channel.id)
    }

    /** Tunes to [channel] if it is part of the authorized [categories]; otherwise nothing changes. */
    fun withChannel(channel: ContentId): AnalogState {
        val category = eligible.firstOrNull { c -> c.channels.any { it.id == channel } } ?: return this
        return select(category, channel)
    }

    /** Tunes to [channel] within [category], as picked from a list. Nothing changes unless the pair is authorized. */
    fun withChannelIn(category: CategoryId, channel: ContentId): AnalogState {
        val target = eligible.firstOrNull { c -> c.id == category && c.channels.any { it.id == channel } } ?: return this
        return select(target, channel)
    }

    // ---- direct access ---------------------------------------------------------------------------

    /** Authorized channels that have a number, home categories first so Favorites never hides the real category. */
    private fun numbered(): List<Pair<Category, Channel>> {
        val fav = app.analo.domain.favorites.Favorites.FAVORITES_CATEGORY
        val ordered = eligible.filter { it.id != fav } + eligible.filter { it.id == fav }
        return ordered.flatMap { c -> c.channels.filter { it.number != null }.map { c to it } }
    }

    /** Every channel number the active profile can tune to. */
    fun channelNumbers(): Set<Int> = numbered().mapTo(HashSet()) { it.second.number!! }

    /** The authorized channel with this number, or null. Prefers the current category when the number is repeated. */
    fun channelByNumber(number: Int): Channel? {
        val matches = numbered().filter { it.second.number == number }
        return (matches.firstOrNull { it.first.id == categoryId } ?: matches.firstOrNull())?.second
    }

    /** Tunes to the channel numbered [number]; null when no authorized channel has it. */
    fun withNumber(number: Int): AnalogState? {
        val matches = numbered().filter { it.second.number == number }
        val hit = matches.firstOrNull { it.first.id == categoryId } ?: matches.firstOrNull() ?: return null
        return select(hit.first, hit.second.id)
    }

    /** Back to the channel watched before this one (the classic "recall" key). */
    fun withPreviousChannel(): AnalogState? = previousChannelId?.let { id -> withChannel(id).takeIf { it != this } }

    /** 1-based position of the current category among the navigable ones, and how many there are. */
    fun categoryPosition(): Pair<Int, Int>? {
        val list = eligible
        val index = list.indexOfFirst { it.id == categoryId }
        return if (index < 0) null else (index + 1) to list.size
    }

    private fun select(category: Category, channel: ContentId) = copy(
        categoryId = category.id,
        channelId = channel,
        previousChannelId = if (channel != channelId) channelId ?: previousChannelId else previousChannelId,
        lastChannelByCategory = lastChannelByCategory + (category.id to channel),
    )

    /** Returns the new index, or null when navigation must not move (single item or hard edge). */
    private fun step(index: Int, step: Int, size: Int): Int? {
        if (size <= 1) return null
        val raw = index + step
        return when {
            raw in 0 until size -> raw
            wraparound -> (raw + size) % size
            else -> null
        }
    }

    /** Applies remembered selection; invalid or unauthorized entries fall back via [normalized]. */
    fun restored(categoryId: CategoryId?, channelId: ContentId?, lastByCategory: Map<CategoryId, ContentId>): AnalogState =
        copy(categoryId = categoryId, channelId = channelId, lastChannelByCategory = lastByCategory).normalized()

    companion object {
        fun initial(categories: List<Category>, wraparound: Boolean = true): AnalogState =
            AnalogState(categories, null, null, wraparound = wraparound).normalized()
    }
}
