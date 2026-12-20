package app.analo.domain.favorites

import app.analo.domain.analog.AnalogAction
import app.analo.domain.analog.AnalogState
import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FavoritesTest {
    private fun id(s: String) = ContentId(s)
    private fun ch(s: String) = Channel(id(s), null, s)
    private val news = Category(CategoryId("news"), "News", listOf(ch("n1"), ch("n2"), ch("n3")))
    private val sports = Category(CategoryId("sports"), "Sports", listOf(ch("s1"), ch("n2")))
    private val admin = Profile(ProfileId("a"), "Admin", ProfileRole.Administrator)
    private val child = Profile(ProfileId("c"), "Kid", ProfileRole.Child)
    private val open = ParentalPolicy()

    @Test fun `toggle adds newest first and removes`() {
        var f = Favorites().toggle(id("a")).toggle(id("b"))
        assertEquals(listOf("b", "a"), f.ids.map { it.value })
        f = f.toggle(id("a"))
        assertEquals(listOf("b"), f.ids.map { it.value })
        assertFalse(id("a") in f)
    }

    @Test fun `favorites are bounded`() {
        var f = Favorites()
        repeat(Favorites.MAX_FAVORITES + 5) { f = f.toggle(id("x$it")) }
        assertEquals(Favorites.MAX_FAVORITES, f.ids.size)
        assertTrue(id("x${Favorites.MAX_FAVORITES + 4}") in f)
        assertFalse(id("x0") in f)
    }

    @Test fun `channel category is null when empty or nothing matches`() {
        assertNull(Favorites().channelCategory(admin, open, listOf(news)))
        assertNull(Favorites(listOf(id("ghost"))).channelCategory(admin, open, listOf(news)))
    }

    @Test fun `channel category keeps catalog order and collapses duplicates`() {
        val f = Favorites().toggle(id("s1")).toggle(id("n2")).toggle(id("n1"))
        val cat = f.channelCategory(admin, open, listOf(news, sports))!!
        assertEquals(Favorites.FAVORITES_CATEGORY, cat.id)
        assertEquals(listOf("n1", "n2", "s1"), cat.channels.map { it.id.value })
    }

    @Test fun `a denied favorite disappears and returns when allowed again`() {
        val f = Favorites().toggle(id("n1")).toggle(id("n2"))
        val denied = ParentalPolicy(denied = setOf(id("n1")))
        assertEquals(listOf("n2"), f.channelCategory(admin, denied, listOf(news))!!.channels.map { it.id.value })
        assertTrue(id("n1") in f) // preference retained, only hidden
        assertEquals(2, f.channelCategory(admin, open, listOf(news))!!.channels.size)
    }

    @Test fun `restricted profile never sees a favorite that is not explicitly allowed`() {
        val f = Favorites().toggle(id("n1")).toggle(id("n2"))
        assertNull(f.channelCategory(child, open, listOf(news)))
        val allowOne = ParentalPolicy(allowed = setOf(id("n2")))
        assertEquals(listOf("n2"), f.channelCategory(child, allowOne, listOf(news))!!.channels.map { it.id.value })
        // Deny overrides allow.
        val both = ParentalPolicy(allowed = setOf(id("n2")), denied = setOf(id("n2")))
        assertNull(f.channelCategory(child, both, listOf(news)))
    }

    @Test fun `select orders newest first and filters unauthorized items`() {
        val items = listOf("m1", "m2", "m3")
        val f = Favorites().toggle(id("m1")).toggle(id("m3")).toggle(id("m2"))
        val denied = ParentalPolicy(denied = setOf(id("m3")))
        assertEquals(listOf("m2", "m1"), f.select(admin, denied, items) { id(it) }.toList())
        assertEquals(emptyList(), f.select(child, open, items) { id(it) })
    }

    @Test fun `favorites category appears first in analog navigation and is reachable`() {
        val f = Favorites().toggle(id("n3"))
        val fav = f.channelCategory(admin, open, listOf(news, sports))!!
        val categories = Authorization.filter(admin, open, listOf(news, sports)).let { listOf(fav) + it }
        var s = AnalogState.initial(categories)
        assertEquals(Favorites.FAVORITES_CATEGORY, s.categoryId)
        s = s.reduce(AnalogAction.NextCategory)
        assertEquals(CategoryId("news"), s.categoryId)
        s = s.reduce(AnalogAction.PreviousCategory)
        assertEquals("n3", s.channelId?.value)
    }

    @Test fun `removing the last favorite drops the category and navigation falls back`() {
        val f = Favorites().toggle(id("n3"))
        val withFav = listOf(f.channelCategory(admin, open, listOf(news))!!, news)
        val s = AnalogState.initial(withFav)
        val after = s.copy(categories = listOf(news)).normalized()
        assertEquals(CategoryId("news"), after.categoryId)
    }
}
