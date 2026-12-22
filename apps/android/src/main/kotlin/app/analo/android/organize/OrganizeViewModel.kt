package app.analo.android.organize

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.analo.android.AppContainer
import app.analo.android.data.CatalogSnapshot
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.layout.CatalogKind
import app.analo.domain.layout.CatalogLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class CheckState { All, Some, None }

data class CategoryRow(val id: CategoryId, val name: String, val total: Int, val shown: Int) {
    val check: CheckState get() = when {
        shown == 0 && total > 0 -> CheckState.None
        shown < total -> CheckState.Some
        else -> CheckState.All
    }
}

data class ItemRow(val id: ContentId, val title: String, val number: Int?, val hidden: Boolean)

/** A number the administrator asked for that another channel already has; waits for a yes or a no. */
data class PendingSwap(val channel: String, val number: Int, val owner: String, internal val layout: CatalogLayout)

data class NumberEdit(val id: ContentId, val name: String, val current: Int?)

data class OrganizeState(
    val kind: CatalogKind = CatalogKind.Live,
    val category: CategoryRow? = null,
    val filter: String = "",
    /** Raw id (category or item) of the row being moved, or null. Moving is off while a filter is active. */
    val moving: String? = null,
    val categories: List<CategoryRow> = emptyList(),
    val items: List<ItemRow> = emptyList(),
    val numberEdit: NumberEdit? = null,
    val pendingSwap: PendingSwap? = null,
    val loading: Boolean = false,
)

/**
 * Edits the household [CatalogLayout]: hide, reorder and renumber live channels, movies and series for every profile.
 * It always works on the *whole* source catalog (hidden items included) and only ever stores ids and numbers.
 * The screen is reachable by an unlocked administrator only; this class does not decide that, the caller does.
 */
class OrganizeViewModel(private val container: AppContainer) : ViewModel() {
    private data class Ui(
        val kind: CatalogKind = CatalogKind.Live,
        val categoryId: CategoryId? = null,
        val filter: String = "",
        val moving: String? = null,
        val numberFor: ContentId? = null,
        val pendingSwap: PendingSwap? = null,
    )

    private val ui = MutableStateFlow(Ui())

    val state: StateFlow<OrganizeState> =
        combine(ui, container.catalog.snapshot, container.layout.state) { u, snap, layout -> build(u, snap, layout) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OrganizeState(loading = true))

    private val layout get() = container.layout.state.value

    // ---- navigation ------------------------------------------------------------------------------------------------

    fun selectKind(kind: CatalogKind) = ui.update { Ui(kind = kind) }
    fun openCategory(id: CategoryId) = ui.update { it.copy(categoryId = id, filter = "", moving = null) }
    fun closeCategory() = ui.update { it.copy(categoryId = null, filter = "", moving = null) }
    fun setFilter(text: String) = ui.update { it.copy(filter = text.take(MAX_FILTER), moving = null) }

    /** Leaves the innermost thing open (a dialog, move mode, a category). Returns false when nothing was open. */
    fun back(): Boolean {
        val u = ui.value
        return when {
            u.pendingSwap != null -> { ui.update { it.copy(pendingSwap = null) }; true }
            u.numberFor != null -> { ui.update { it.copy(numberFor = null) }; true }
            u.moving != null -> { ui.update { it.copy(moving = null) }; true }
            u.categoryId != null -> { closeCategory(); true }
            else -> false
        }
    }

    // ---- hide / show -----------------------------------------------------------------------------------------------

    /** All shown: hide the category (items keep their own state). Otherwise show everything in it. */
    fun toggleCategory(id: CategoryId) {
        val kind = ui.value.kind
        val row = state.value.categories.firstOrNull { it.id == id } ?: return
        val source = sourceOf(kind).firstOrNull { it.id == id } ?: return
        update {
            if (row.check == CheckState.All) it.setCategoryHidden(kind, id, true)
            else it.setAllHidden(kind, id, source.items.map { i -> i.id }, false)
        }
    }

    fun toggleItem(id: ContentId) {
        val kind = ui.value.kind
        val hidden = id in layout.section(kind).hiddenItems
        update { it.setItemsHidden(kind, listOf(id), !hidden) }
    }

    /** Shows or hides every item of the open category (not only the filtered ones). */
    fun setAllInCategory(hidden: Boolean) {
        val u = ui.value
        val cat = u.categoryId ?: return
        val source = sourceOf(u.kind).firstOrNull { it.id == cat } ?: return
        update { it.setAllHidden(u.kind, cat, source.items.map { i -> i.id }, hidden) }
    }

    // ---- ordering --------------------------------------------------------------------------------------------------

    fun startMove(raw: String) = ui.update { if (it.filter.isEmpty()) it.copy(moving = raw) else it }
    fun stopMove() = ui.update { it.copy(moving = null) }

    /** Moves the row being moved by [delta] places inside the full (unfiltered) arrangement. */
    fun moveBy(delta: Int) {
        val u = ui.value
        val raw = u.moving ?: return
        if (u.categoryId == null) {
            val order = arrangedAll(u.kind).map { it.id.value }.toMutableList()
            if (!shift(order, raw, delta)) return
            update { it.withCategoryOrder(u.kind, order.map(::CategoryId)) }
        } else {
            val source = arrangedAll(u.kind).firstOrNull { it.id == u.categoryId } ?: return
            val order = source.items.map { it.id.value }.toMutableList()
            if (!shift(order, raw, delta)) return
            update { it.withItemOrder(u.kind, u.categoryId, order.map(::ContentId)) }
        }
    }

    private fun shift(order: MutableList<String>, raw: String, delta: Int): Boolean {
        val from = order.indexOf(raw)
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (from < 0 || from == to) return false
        order.add(to, order.removeAt(from))
        return true
    }

    fun sortOpenCategoryByNumber() {
        val u = ui.value
        val cat = u.categoryId ?: return
        if (u.kind != CatalogKind.Live) return
        val channels = liveChannelsOf(cat)
        update { it.withItemOrder(CatalogKind.Live, cat, it.sortedByNumber(channels)) }
    }

    /** Forgets the arrangement (order and numbers) of the open category, or the section's category order. */
    fun resetOrder() {
        val u = ui.value
        val cat = u.categoryId
        update {
            val next = it.resetOrder(u.kind, cat)
            if (cat != null && u.kind == CatalogKind.Live) next.resetNumbers(liveChannelsOf(cat).map { c -> c.id }) else next
        }
    }

    /** Back to the source: nothing hidden, source order and numbers, for the current tab. */
    fun resetSection() {
        val kind = ui.value.kind
        update {
            val cleared = it.with(kind, app.analo.domain.layout.Section())
            if (kind == CatalogKind.Live) cleared.resetNumbers() else cleared
        }
        ui.update { it.copy(categoryId = null, moving = null) }
    }

    // ---- numbers ---------------------------------------------------------------------------------------------------

    fun editNumber(id: ContentId) = ui.update { it.copy(numberFor = id) }

    /** Applies [number] to the channel being edited. A taken number asks before swapping, so no duplicates appear. */
    fun submitNumber(number: Int) {
        val id = ui.value.numberFor ?: return
        val channels = allLiveChannels()
        val change = layout.assignNumber(channels, id, number) ?: return
        val me = channels.firstOrNull { it.id == id }?.name.orEmpty()
        val owner = change.swappedWith?.let { o -> channels.firstOrNull { it.id == o }?.name }
        ui.update { it.copy(numberFor = null) }
        if (owner == null) container.layout.save(change.layout)
        else ui.update { it.copy(pendingSwap = PendingSwap(me, number, owner, change.layout)) }
    }

    fun confirmSwap() {
        val p = ui.value.pendingSwap ?: return
        container.layout.save(p.layout)
        ui.update { it.copy(pendingSwap = null) }
    }

    fun clearNumber() {
        val id = ui.value.numberFor ?: return
        update { it.resetNumbers(listOf(id)) }
        ui.update { it.copy(numberFor = null) }
    }

    // ---- internals -------------------------------------------------------------------------------------------------

    private fun update(block: (CatalogLayout) -> CatalogLayout) = container.layout.update(block)

    private class Src(val id: CategoryId, val name: String, val items: List<SrcItem>)
    private class SrcItem(val id: ContentId, val title: String, val number: Int?)

    private fun sourceOf(kind: CatalogKind, from: CatalogSnapshot = container.catalog.snapshot.value): List<Src> = when (kind) {
        CatalogKind.Live -> from.catalog.categories.map { c -> Src(c.id, c.name, c.channels.map { SrcItem(it.id, it.name, it.number) }) }
        CatalogKind.Movies -> from.catalog.movies.map { c -> Src(c.id, c.name, c.movies.map { SrcItem(it.id, it.title, null) }) }
        CatalogKind.Series -> from.catalog.series.map { c -> Src(c.id, c.name, c.series.map { SrcItem(it.id, it.title, null) }) }
    }

    private fun allLiveChannels(): List<Channel> = container.catalog.snapshot.value.catalog.categories.flatMap { it.channels }
    private fun liveChannelsOf(cat: CategoryId): List<Channel> =
        container.catalog.snapshot.value.catalog.categories.firstOrNull { it.id == cat }?.channels.orEmpty()

    /** The source in the user's order, with nothing filtered out, so hidden rows can still be reached and un-hidden. */
    private fun arrangedAll(kind: CatalogKind, snap: CatalogSnapshot = container.catalog.snapshot.value, l: CatalogLayout = layout): List<Src> {
        val shownAll = l.with(kind, l.section(kind).copy(hiddenCategories = emptySet(), hiddenItems = emptySet()))
        val cat = snap.catalog
        return when (kind) {
            CatalogKind.Live -> shownAll.applyLive(cat.categories).map { c -> Src(c.id, c.name, c.channels.map { SrcItem(it.id, it.name, it.number) }) }
            CatalogKind.Movies -> shownAll.applyMovies(cat.movies).map { c -> Src(c.id, c.name, c.movies.map { SrcItem(it.id, it.title, null) }) }
            CatalogKind.Series -> shownAll.applySeries(cat.series).map { c -> Src(c.id, c.name, c.series.map { SrcItem(it.id, it.title, null) }) }
        }
    }

    private fun build(u: Ui, snap: CatalogSnapshot, l: CatalogLayout): OrganizeState {
        val section = l.section(u.kind)
        val arranged = arrangedAll(u.kind, snap, l)
        val rows = arranged.map { c ->
            val hiddenInside = c.items.count { it.id in section.hiddenItems }
            CategoryRow(c.id, c.name, c.items.size, if (c.id in section.hiddenCategories) 0 else c.items.size - hiddenInside)
        }
        val open = u.categoryId?.let { id -> rows.firstOrNull { it.id == id } }
        val items = if (open == null) emptyList() else {
            val q = u.filter.trim()
            arranged.first { it.id == open.id }.items
                .filter { q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.number?.toString()?.contains(q) == true }
                .map { ItemRow(it.id, it.title, it.number, it.id in section.hiddenItems) }
        }
        val edit = u.numberFor?.let { id ->
            snap.catalog.categories.asSequence().flatMap { it.channels }.firstOrNull { it.id == id }
                ?.let { NumberEdit(it.id, it.name, l.effectiveNumber(it)) }
        }
        return OrganizeState(
            kind = u.kind, category = open, filter = u.filter, moving = u.moving, categories = rows, items = items,
            numberEdit = edit, pendingSwap = u.pendingSwap, loading = snap.loading && rows.isEmpty(),
        )
    }

    private companion object { const val MAX_FILTER = 60 }
}
