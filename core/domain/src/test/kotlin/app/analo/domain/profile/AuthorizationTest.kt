package app.analo.domain.profile

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthorizationTest {
    private fun id(s: String) = ContentId(s)
    private val admin = Profile(ProfileId("a"), "Admin", ProfileRole.Administrator)
    private val child = Profile(ProfileId("c"), "Kid", ProfileRole.Child)
    private val guest = Profile(ProfileId("g"), "Guest", ProfileRole.Guest)
    private val catalog = listOf(
        Category(CategoryId("x"), "X", listOf(Channel(id("ok"), 1, "Ok"), Channel(id("new"), 2, "NewlyImported"))),
        Category(CategoryId("adult"), "Adult", listOf(Channel(id("adult1"), 3, "A"))),
    )

    @Test fun `administrator sees everything not denied`() {
        val policy = ParentalPolicy(denied = setOf(id("adult1")))
        assertTrue(Authorization.canAccess(admin, policy, id("new")))
        assertFalse(Authorization.canAccess(admin, policy, id("adult1")))
    }

    @Test fun `restricted profiles default to deny and new content stays hidden`() {
        val policy = ParentalPolicy(allowed = setOf(id("ok")))
        val visible = Authorization.filter(child, policy, catalog)
        assertEquals(listOf("ok"), visible.flatMap { it.channels }.map { it.id.value })
        assertFalse(Authorization.canAccess(child, policy, id("new")))
        assertFalse(Authorization.canAccess(child, ParentalPolicy(), id("ok")))
    }

    @Test fun `deny overrides allow`() {
        val policy = ParentalPolicy(allowed = setOf(id("ok")), denied = setOf(id("ok")))
        assertFalse(Authorization.canAccess(child, policy, id("ok")))
    }

    @Test fun `guest is restricted and empty categories are dropped`() {
        assertTrue(guest.isRestricted)
        assertEquals(emptyList(), Authorization.filter(guest, ParentalPolicy(), catalog))
        val names = Authorization.filter(child, ParentalPolicy(allowed = setOf(id("ok"))), catalog).map { it.name }
        assertEquals(listOf("X"), names)
    }
}
