package app.analo.domain.epg

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpgTest {
    private val ch = ContentId("ch1")
    private val hour = 3_600_000L
    private val now = 100 * hour

    private fun p(title: String, startH: Double, endH: Double, channel: ContentId = ch) =
        Program(channel, title, (startH * hour).toLong(), (endH * hour).toLong())

    @Test fun `now and next resolve with an injected clock`() {
        val list = EpgRules.normalize(listOf(p("A", 99.0, 100.5), p("B", 100.5, 102.0), p("C", 102.0, 103.0)), now)
        val nn = EpgRules.nowNext(list, now)
        assertEquals("A", nn.now?.title)
        assertEquals("B", nn.next?.title)
        val later = EpgRules.nowNext(list, (100.6 * hour).toLong())
        assertEquals("B", later.now?.title)
        assertEquals("C", later.next?.title)
    }

    @Test fun `end is exclusive and a gap yields only next`() {
        val list = listOf(p("A", 98.0, 99.0), p("B", 101.0, 102.0))
        val gap = EpgRules.nowNext(list, now)
        assertNull(gap.now)
        assertEquals("B", gap.next?.title)
        assertEquals("B", EpgRules.nowNext(list, 101 * hour).now?.title)
        assertNull(EpgRules.nowNext(list, 102 * hour).now)
    }

    @Test fun `empty or finished schedules have no now or next`() {
        assertTrue(EpgRules.nowNext(emptyList(), now).isEmpty)
        assertTrue(EpgRules.nowNext(listOf(p("A", 90.0, 91.0)), now).isEmpty)
    }

    @Test fun `ordering and overlap handling`() {
        val list = EpgRules.normalize(listOf(p("B", 100.0, 102.0), p("A", 99.0, 100.5), p("Dup", 100.0, 101.0)), now)
        assertEquals(listOf("A", "Dup"), list.map { it.title }) // same start: the shorter one is kept
        assertEquals((100 * hour), list[0].end) // A truncated where the next starts
    }

    @Test fun `invalid entries are dropped`() {
        val list = EpgRules.normalize(listOf(p(" ", 100.0, 101.0), p("Zero", 100.0, 100.0), p("Neg", 101.0, 100.0), p("Ok", 100.0, 101.0)), now)
        assertEquals(listOf("Ok"), list.map { it.title })
    }

    @Test fun `retention is bounded in time and count`() {
        val old = p("Old", 10.0, 11.0)
        val far = p("Far", 400.0, 401.0)
        val many = (0 until 100).map { p("P$it", 100.0 + it, 101.0 + it) }
        val list = EpgRules.normalize(listOf(old, far) + many, now, maxPrograms = 5)
        assertEquals(5, list.size)
        assertTrue(list.none { it.title == "Old" || it.title == "Far" })
    }

    @Test fun `guide is default deny per profile`() {
        val other = ContentId("hidden")
        val guide = EpgGuide(mapOf(ch to listOf(p("A", 99.0, 101.0)), other to listOf(p("X", 99.0, 101.0, other))))
        val kid = Profile(ProfileId("k"), "Kid", ProfileRole.Child)
        assertTrue(guide.authorizedFor(kid, ParentalPolicy()).byChannel.isEmpty())
        val allowed = guide.authorizedFor(kid, ParentalPolicy(allowed = setOf(ch)))
        assertEquals(setOf(ch), allowed.byChannel.keys)
        assertTrue(allowed.nowNext(other, now).isEmpty)
        val denied = guide.authorizedFor(kid, ParentalPolicy(allowed = setOf(ch, other), denied = setOf(other)))
        assertEquals(setOf(ch), denied.byChannel.keys)
        val admin = Profile(ProfileId("a"), "Admin", ProfileRole.Administrator)
        assertEquals(2, guide.authorizedFor(admin, ParentalPolicy(denied = emptySet())).byChannel.size)
    }
}

class GuideWindowTest {
    private val span = 180L
    private fun p(s: Long, e: Long) = Program(app.analo.domain.catalog.ContentId("c"), "t", s, e)

    @kotlin.test.Test fun `a visible program keeps the window`() =
        kotlin.test.assertEquals(100L, GuideWindow.reveal(p(120, 200), 100, span))

    @kotlin.test.Test fun `a program before the window moves it back`() =
        kotlin.test.assertEquals(40L, GuideWindow.reveal(p(40, 90), 100, span))

    @kotlin.test.Test fun `a program past the window moves it forward`() =
        kotlin.test.assertEquals(120L, GuideWindow.reveal(p(200, 300), 100, span))

    @kotlin.test.Test fun `a very long program shows its start`() =
        kotlin.test.assertEquals(250L, GuideWindow.reveal(p(250, 900), 100, span))
}
