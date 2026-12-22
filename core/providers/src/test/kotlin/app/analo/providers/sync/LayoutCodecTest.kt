package app.analo.providers.sync

import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.layout.CatalogKind
import app.analo.domain.layout.CatalogLayout
import app.analo.domain.sync.SyncKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LayoutCodecTest {
    private val layout = CatalogLayout(numbers = mapOf(ContentId("xt:live:2") to 105, ContentId("xt:live:1") to 7))
        .setCategoryHidden(CatalogKind.Live, CategoryId("c9"), true)
        .setItemsHidden(CatalogKind.Live, listOf(ContentId("xt:live:3"), ContentId("xt:live:1")), true)
        .withCategoryOrder(CatalogKind.Live, listOf(CategoryId("c2"), CategoryId("c1")))
        .withItemOrder(CatalogKind.Live, CategoryId("c1"), listOf(ContentId("xt:live:2"), ContentId("xt:live:1")))
        .setItemsHidden(CatalogKind.Movies, listOf(ContentId("xt:vod:5")), true)
        .setCategoryHidden(CatalogKind.Series, CategoryId("s1"), true)

    @Test fun `layout round trips`() {
        assertEquals(layout, SyncCodec.decodeLayout(SyncCodec.encodeLayout(layout)))
        assertEquals(CatalogLayout(), SyncCodec.decodeLayout(SyncCodec.encodeLayout(CatalogLayout())))
    }

    @Test fun `encoding is deterministic regardless of insertion order`() {
        val a = CatalogLayout(numbers = mapOf(ContentId("b") to 2, ContentId("a") to 1))
            .setItemsHidden(CatalogKind.Live, listOf(ContentId("y"), ContentId("x")), true)
        val b = CatalogLayout(numbers = mapOf(ContentId("a") to 1, ContentId("b") to 2))
            .setItemsHidden(CatalogKind.Live, listOf(ContentId("x"), ContentId("y")), true)
        assertEquals(SyncCodec.encodeLayout(a), SyncCodec.encodeLayout(b))
    }

    @Test fun `the layout is one household record`() {
        assertEquals(SyncKind.Layout, SyncCodec.layoutKey().kind)
        assertEquals("layout", SyncKind.Layout.wire)
        assertEquals(SyncKind.Layout, SyncKind.fromWire("layout"))
    }

    @Test fun `missing sections decode as empty`() {
        assertEquals(CatalogLayout(), SyncCodec.decodeLayout("{}"))
    }

    @Test fun `malformed or out of range layouts are rejected`() {
        assertNull(SyncCodec.decodeLayout("not json"))
        assertNull(SyncCodec.decodeLayout("""{"live":"x"}"""))
        assertNull(SyncCodec.decodeLayout("""{"live":{"hi":[1]}}"""))
        assertNull(SyncCodec.decodeLayout("""{"live":{"hi":[""]}}"""))
        assertNull(SyncCodec.decodeLayout("""{"num":{"a":0}}"""))
        assertNull(SyncCodec.decodeLayout("""{"num":{"a":10000}}"""))
        assertNull(SyncCodec.decodeLayout("""{"num":{"a":"7"}}"""))
        assertNotNull(SyncCodec.decodeLayout("""{"num":{"a":7}}"""))
    }

    @Test fun `oversized id lists are rejected`() {
        val ids = (0..SyncCodec.MAX_LAYOUT_IDS).joinToString(",") { "\"i$it\"" }
        assertNull(SyncCodec.decodeLayout("""{"live":{"hi":[$ids]}}"""))
    }
}
