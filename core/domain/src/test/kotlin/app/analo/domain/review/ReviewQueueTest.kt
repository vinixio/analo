package app.analo.domain.review

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.PolicyEditor
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReviewQueueTest {
    private val a = ContentId("a"); private val b = ContentId("b"); private val c = ContentId("c")

    @Test fun `everything is pending until reviewed and import never reviews`() {
        assertEquals(listOf(a, b), ReviewQueue.pending(listOf(a, b), emptySet()))
    }

    @Test fun `only ids missing from the reviewed set are new, in catalog order`() {
        assertEquals(listOf(c, b), ReviewQueue.pending(listOf(c, a, b, c), setOf(a)))
    }

    @Test fun `deciding marks items reviewed and a refresh with new ids only reports those`() {
        val reviewed = ReviewQueue.markReviewed(emptySet(), listOf(a, b))
        assertTrue(ReviewQueue.pending(listOf(a, b), reviewed).isEmpty())
        assertEquals(listOf(c), ReviewQueue.pending(listOf(a, b, c), reviewed))
    }

    @Test fun `forgetUnknown prunes removed ids but never on an empty catalog`() {
        assertEquals(setOf(a), ReviewQueue.forgetUnknown(setOf(a, b), listOf(a, c)))
        assertEquals(setOf(a, b), ReviewQueue.forgetUnknown(setOf(a, b), emptyList()))
    }

    @Test fun `pending items stay hidden from a restricted profile`() {
        val child = Profile(ProfileId("k"), "Kid", ProfileRole.Child)
        val pending = ReviewQueue.pending(listOf(a, b), emptySet())
        assertTrue(pending.none { Authorization.canAccess(child, ParentalPolicy(), it) })
        val allowed = PolicyEditor.setVisible(child, ParentalPolicy(), listOf(a), true)
        assertTrue(Authorization.canAccess(child, allowed, a))
        assertFalse(Authorization.canAccess(child, allowed, b))
    }
}
