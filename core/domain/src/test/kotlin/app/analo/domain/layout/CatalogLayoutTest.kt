package app.analo.domain.layout

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogLayoutTest {
    private fun ch(n: Int, number: Int? = n) = Channel(ContentId("c$n"), number, "Channel $n")
    private val news = Category(CategoryId("news"), "News", listOf(ch(1), ch(2), ch(3)))
    private val kids = Category(CategoryId("kids"), "Kids", listOf(ch(4), ch(5)))
    private val source = listOf(news, kids)
    private fun ids(c: Category) = c.channels.map { it.id.value }

    @Test fun `an empty layout changes nothing`() {
        assertTrue(CatalogLayout().isEmpty)
        assertEquals(source, CatalogLayout().applyLive(source))
    }

    @Test fun `hidden categories and channels disappear`() {
        val layout = CatalogLayout()
            .setCategoryHidden(CatalogKind.Live, CategoryId("kids"), true)
            .setItemsHidden(CatalogKind.Live, listOf(ContentId("c2")), true)
        val out = layout.applyLive(source)
        assertEquals(listOf("news"), out.map { it.id.value })
        assertEquals(listOf("c1", "c3"), ids(out.single()))
    }

    @Test fun `showing a category again restores its channels' own state`() {
        val hidden = CatalogLayout().setItemsHidden(CatalogKind.Live, listOf(ContentId("c4")), true)
            .setCategoryHidden(CatalogKind.Live, CategoryId("kids"), true)
        val shown = hidden.setCategoryHidden(CatalogKind.Live, CategoryId("kids"), false).applyLive(source)
        assertEquals(listOf("c5"), ids(shown.first { it.id.value == "kids" }))
    }

    @Test fun `setAllHidden hides and shows a whole category with its items`() {
        val all = kids.channels.map { it.id }
        val hidden = CatalogLayout().setAllHidden(CatalogKind.Live, kids.id, all, true)
        assertEquals(listOf("news"), hidden.applyLive(source).map { it.id.value })
        val shown = hidden.setAllHidden(CatalogKind.Live, kids.id, all, false)
        assertEquals(source, shown.applyLive(source))
    }

    @Test fun `arranged order comes first and new content is appended`() {
        val layout = CatalogLayout()
            .withCategoryOrder(CatalogKind.Live, listOf(CategoryId("kids")))
            .withItemOrder(CatalogKind.Live, CategoryId("news"), listOf(ContentId("c3"), ContentId("c1")))
        val out = layout.applyLive(source)
        assertEquals(listOf("kids", "news"), out.map { it.id.value })
        // c2 was not arranged, so it stays after the arranged ones.
        assertEquals(listOf("c3", "c1", "c2"), ids(out.last()))
        // A channel that appears later is appended, never lost.
        val grown = news.copy(channels = news.channels + ch(9))
        assertEquals(listOf("c3", "c1", "c2", "c9"), ids(layout.applyLive(listOf(grown, kids)).last()))
    }

    @Test fun `numbers override the source and can number channels that had none`() {
        val noNumber = Category(CategoryId("m3u"), "M3U", listOf(ch(7, number = null)))
        val layout = CatalogLayout(numbers = mapOf(ContentId("c1") to 101, ContentId("c7") to 7))
        val out = layout.applyLive(listOf(news, noNumber))
        assertEquals(101, out[0].channels[0].number)
        assertEquals(2, out[0].channels[1].number)
        assertEquals(7, out[1].channels[0].number)
    }

    @Test fun `assigning a free number just sets it`() {
        val all = source.flatMap { it.channels }
        val change = CatalogLayout().assignNumber(all, ContentId("c1"), 50)!!
        assertNull(change.swappedWith)
        assertEquals(50, change.layout.numbers[ContentId("c1")])
    }

    @Test fun `assigning a taken number swaps with its owner`() {
        val all = source.flatMap { it.channels }
        val change = CatalogLayout().assignNumber(all, ContentId("c1"), 4)!!
        assertEquals(ContentId("c4"), change.swappedWith)
        val applied = change.layout.applyLive(source)
        val numbers = applied.flatMap { it.channels }.associate { it.id.value to it.number }
        assertEquals(4, numbers["c1"])
        assertEquals(1, numbers["c4"])
        // Numbers stay unique after the swap.
        assertEquals(numbers.size, numbers.values.toSet().size)
    }

    @Test fun `swap works on top of an earlier override and keeps numbers unique`() {
        val all = source.flatMap { it.channels }
        val first = CatalogLayout().assignNumber(all, ContentId("c1"), 4)!!.layout
        val second = first.assignNumber(all, ContentId("c2"), 4)!!
        assertEquals(ContentId("c1"), second.swappedWith)
        val numbers = second.layout.applyLive(source).flatMap { it.channels }.associate { it.id.value to it.number }
        assertEquals(4, numbers["c2"])
        assertEquals(numbers.size, numbers.values.toSet().size)
    }

    @Test fun `invalid numbers and unknown channels are refused`() {
        val all = source.flatMap { it.channels }
        assertNull(CatalogLayout().assignNumber(all, ContentId("c1"), 0))
        assertNull(CatalogLayout().assignNumber(all, ContentId("c1"), 10_000))
        assertNull(CatalogLayout().assignNumber(all, ContentId("nope"), 5))
    }

    @Test fun `sorting by number keeps numberless channels at the end`() {
        val list = listOf(ch(1, 30), ch(2, null), ch(3, 10))
        assertEquals(listOf("c3", "c1", "c2"), CatalogLayout().sortedByNumber(list).map { it.value })
    }

    @Test fun `reset order keeps hiding and numbers`() {
        val layout = CatalogLayout(numbers = mapOf(ContentId("c1") to 9))
            .withCategoryOrder(CatalogKind.Live, listOf(CategoryId("kids")))
            .setCategoryHidden(CatalogKind.Live, CategoryId("news"), true)
            .resetOrder(CatalogKind.Live, null)
        assertTrue(layout.live.categoryOrder.isEmpty())
        assertEquals(setOf(CategoryId("news")), layout.live.hiddenCategories)
        assertEquals(9, layout.numbers[ContentId("c1")])
    }

}
