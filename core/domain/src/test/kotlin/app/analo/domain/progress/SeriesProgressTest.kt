package app.analo.domain.progress

import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.Season
import app.analo.domain.catalog.Series
import app.analo.domain.catalog.SeriesCategory
import app.analo.domain.catalog.SeriesDetail
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.canAccessEpisode
import app.analo.domain.profile.filterSeries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesProgressTest {
    private val me = ProfileId("p")
    private val sid = ContentId("xt:series:1")
    private fun ep(id: Int, season: Int, n: Int, sid: ContentId = this.sid) =
        Episode(ContentId("xt:episode:$id"), sid, season, n, "E$id", 40 * 60_000L)
    private val detail = SeriesDetail(
        Series(sid, "Harbor Tales"),
        listOf(Season(1, listOf(ep(11, 1, 1), ep(12, 1, 2))), Season(2, listOf(ep(21, 2, 1)))),
    )
    private fun rec(id: Int, status: ProgressStatus, at: Long, pos: Long = 0, max: Long = pos, hidden: Boolean = false) =
        PlaybackProgress(ProgressKey(me, ContentId("xt:episode:$id")), pos, max, 40 * 60_000L, status, at, hidden)
    private fun pick(vararg r: PlaybackProgress) = SeriesContinueWatching.pick(detail, r.associateBy { it.key.content })

    @Test fun `no progress gives no card`() = assertNull(pick())

    @Test fun `in progress episode is the card`() {
        val card = pick(rec(12, ProgressStatus.InProgress, 10, pos = 120_000))!!
        assertEquals("xt:episode:12", card.episode.id.value)
        assertEquals(120_000, card.progress!!.positionMs)
    }

    @Test fun `barely started episode is ignored`() = assertNull(pick(rec(11, ProgressStatus.InProgress, 10, pos = 5_000)))

    @Test fun `completed episode advances to the next one across seasons`() {
        val a = pick(rec(11, ProgressStatus.Completed, 10))!!
        assertEquals("xt:episode:12", a.episode.id.value); assertNull(a.progress)
        val b = pick(rec(11, ProgressStatus.Completed, 5), rec(12, ProgressStatus.Completed, 10))!!
        assertEquals("xt:episode:21", b.episode.id.value)
    }

    @Test fun `finished series has no card`() =
        assertNull(pick(rec(11, ProgressStatus.Completed, 1), rec(12, ProgressStatus.Completed, 2), rec(21, ProgressStatus.Completed, 3)))

    @Test fun `most recent episode wins over an older one in progress`() {
        val card = pick(rec(21, ProgressStatus.InProgress, 5, pos = 60_000), rec(11, ProgressStatus.Completed, 9))!!
        assertEquals("xt:episode:12", card.episode.id.value)
    }

    @Test fun `next episode skips completed ones and reuses its own progress`() {
        val card = pick(rec(11, ProgressStatus.Completed, 10), rec(12, ProgressStatus.InProgress, 3, pos = 90_000))!!
        assertEquals("xt:episode:12", card.episode.id.value)
        assertEquals(90_000, card.progress!!.positionMs)
    }

    @Test fun `hidden anchor hides the card until something new is played`() {
        assertNull(pick(rec(11, ProgressStatus.Completed, 10, hidden = true)))
        assertEquals("xt:episode:21", pick(rec(11, ProgressStatus.Completed, 10, hidden = true), rec(12, ProgressStatus.Completed, 11))!!.episode.id.value)
    }

    @Test fun `marking unwatched does not erase an earlier completed episode card`() {
        val card = pick(rec(11, ProgressStatus.Completed, 5), rec(12, ProgressStatus.InProgress, 9, pos = 0, max = 0))!!
        assertEquals("xt:episode:12", card.episode.id.value)
    }

    @Test fun `one card per series sorted by recency and filtered by authorization`() {
        val other = SeriesDetail(Series(ContentId("xt:series:2"), "Other"), listOf(Season(1, listOf(ep(31, 1, 1, ContentId("xt:series:2")), ep(32, 1, 2, ContentId("xt:series:2"))))))
        val progress = listOf(
            rec(11, ProgressStatus.InProgress, 5, pos = 60_000), rec(12, ProgressStatus.InProgress, 4, pos = 60_000),
            rec(31, ProgressStatus.Completed, 9),
        )
        val admin = Profile(me, "A", ProfileRole.Administrator)
        val cards = SeriesContinueWatching.cards(listOf(detail, other), progress, admin, ParentalPolicy())
        assertEquals(listOf(ContentId("xt:series:2"), sid), cards.map { it.detail.series.id })
        val child = Profile(me, "K", ProfileRole.Child)
        assertEquals(listOf(sid), SeriesContinueWatching.cards(listOf(detail, other), progress, child, ParentalPolicy(allowed = setOf(sid))).map { it.detail.series.id })
        assertTrue(SeriesContinueWatching.cards(listOf(detail, other), progress, child, ParentalPolicy()).isEmpty())
    }

    @Test fun `series authorization is default deny and episodes inherit it`() {
        val child = Profile(ProfileId("c"), "K", ProfileRole.Child)
        val cats = listOf(SeriesCategory(CategoryId("c"), "Drama", listOf(detail.series, Series(ContentId("xt:series:2"), "Hidden"))))
        val policy = ParentalPolicy(allowed = setOf(sid))
        assertEquals(listOf(sid), Authorization.filterSeries(child, policy, cats).flatMap { it.series }.map { it.id })
        assertTrue(Authorization.canAccessEpisode(child, policy, sid))
        assertFalse(Authorization.canAccessEpisode(child, ParentalPolicy(), sid))
        assertFalse(Authorization.canAccessEpisode(child, ParentalPolicy(allowed = setOf(sid), denied = setOf(sid)), sid))
        // An allowed episode id alone never authorizes anything.
        assertFalse(Authorization.canAccess(child, ParentalPolicy(allowed = setOf(ContentId("xt:episode:11"))), sid))
        assertTrue(Authorization.filterSeries(child, ParentalPolicy(), cats).isEmpty())
    }
}
