package app.analo.domain.progress

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressTest {
    private class MemoryStore : ProgressStore {
        val map = linkedMapOf<ProgressKey, PlaybackProgress>()
        var writes = 0
        override fun get(key: ProgressKey) = map[key]
        override fun put(progress: PlaybackProgress) { writes++; map[progress.key] = progress }
        override fun listForProfile(profile: ProfileId) = map.values.filter { it.key.profile == profile }
    }

    private var now = 1_000_000L
    private val store = MemoryStore()
    private val writer = CheckpointWriter(store, { now })
    private val actions = ProgressActions(store, { now })
    private val a = ProfileId("a")
    private val b = ProfileId("b")
    private val movie = ContentId("xt:vod:1")
    private val min = 60_000L
    private fun key(p: ProfileId = a, c: ContentId = movie) = ProgressKey(p, c)
    private fun sample(id: Long, pos: Long, dur: Long? = 100 * min, seekable: Boolean = true, ended: Boolean = false) =
        PlaybackSample(id, pos, dur, seekable, ended)

    @Test fun `writes at most once per five seconds`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 10_000)); assertEquals(1, store.writes)
        now += 2_000; writer.onSample(sample(s, 12_000)); assertEquals(1, store.writes)
        now += 3_000; writer.onSample(sample(s, 15_000)); assertEquals(2, store.writes)
        assertEquals(15_000, store.get(key())!!.positionMs)
    }

    @Test fun `flush writes the latest sample immediately`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 10_000))
        now += 1_000; writer.onSample(sample(s, 11_000))
        writer.flush(FlushReason.Pause)
        assertEquals(11_000, store.get(key())!!.positionMs)
    }

    @Test fun `transient zero does not overwrite a valid position`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 30_000))
        now += 6_000; writer.onSample(sample(s, 0))
        assertEquals(30_000, store.get(key())!!.positionMs)
    }

    @Test fun `stale session callbacks are ignored`() {
        val old = writer.begin(a, movie)
        writer.onSample(sample(old, 20_000))
        val fresh = writer.begin(b, movie)
        now += 6_000
        writer.onSample(sample(old, 99_000))
        assertEquals(20_000, store.get(key(a))!!.positionMs)
        assertNull(store.get(key(b)))
        assertTrue(fresh != old)
    }

    @Test fun `switching content flushes the previous session`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 10_000))
        now += 1_000; writer.onSample(sample(s, 12_000))
        writer.begin(a, ContentId("xt:vod:2"))
        assertEquals(12_000, store.get(key())!!.positionMs)
    }

    @Test fun `non seekable streams never write progress`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 10_000, dur = null, seekable = false))
        writer.flush(FlushReason.Exit)
        assertNull(store.get(key()))
    }

    @Test fun `profiles are isolated`() {
        val sa = writer.begin(a, movie); writer.onSample(sample(sa, 40_000)); writer.end()
        assertNull(store.get(key(b)))
        assertEquals(40_000, store.get(key(a))!!.positionMs)
    }

    @Test fun `completes at ninety five percent and on natural end`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 96 * min))
        assertEquals(ProgressStatus.Completed, store.get(key())!!.status)
        val s2 = writer.begin(a, ContentId("m2"))
        writer.onSample(sample(s2, 10 * min, ended = true))
        assertEquals(ProgressStatus.Completed, store.get(key(c = ContentId("m2")))!!.status)
    }

    @Test fun `unknown duration is never watched`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 500 * min, dur = null))
        assertEquals(ProgressStatus.InProgress, store.get(key())!!.status)
    }

    @Test fun `rewinding keeps the maximum reached`() {
        val s = writer.begin(a, movie)
        writer.onSample(sample(s, 50 * min))
        now += 6_000; writer.onSample(sample(s, 10 * min))
        val p = store.get(key())!!
        assertEquals(10 * min, p.positionMs); assertEquals(50 * min, p.maxPositionMs)
    }

    @Test fun `resume policy`() {
        val s = writer.begin(a, movie); writer.onSample(sample(s, 30 * min)); writer.end()
        assertEquals(ResumeDecision.Resume(30 * min), ResumePolicy.decide(store.get(key()), 100 * min))
        assertEquals(ResumeDecision.Resume(10 * min - 1), ResumePolicy.decide(store.get(key()), 10 * min))
        assertEquals(ResumeDecision.FromStart, ResumePolicy.decide(null, 100 * min))
    }

    @Test fun `barely started and completed content starts from the beginning`() {
        val s = writer.begin(a, movie); writer.onSample(sample(s, 5_000)); writer.end()
        assertEquals(ResumeDecision.FromStart, ResumePolicy.decide(store.get(key()), 100 * min))
        actions.markWatched(key())
        assertEquals(ResumeDecision.FromStart, ResumePolicy.decide(store.get(key()), 100 * min))
    }

    @Test fun `opening content without playing does not reset progress`() {
        val s = writer.begin(a, movie); writer.onSample(sample(s, 30 * min)); writer.end()
        writer.begin(a, movie); writer.end()
        assertEquals(30 * min, store.get(key())!!.positionMs)
    }

    @Test fun `start over resets only that profile`() {
        for (p in listOf(a, b)) { val s = writer.begin(p, movie); writer.onSample(sample(s, 30 * min)); writer.end() }
        actions.startOver(key(a))
        assertEquals(0, store.get(key(a))!!.positionMs)
        assertEquals(30 * min, store.get(key(b))!!.positionMs)
    }

    @Test fun `continue watching is recent first, visible and authorized`() {
        val admin = Profile(a, "A", ProfileRole.Administrator)
        val m2 = ContentId("m2"); val m3 = ContentId("m3"); val m4 = ContentId("m4")
        for (c in listOf(movie, m2, m3, m4)) { val s = writer.begin(a, c); writer.onSample(sample(s, 20 * min)); now += 1_000; writer.end() }
        actions.removeFromContinueWatching(key(c = m3))
        actions.markWatched(key(c = m4))
        val ids = ContinueWatching.list(store, admin, ParentalPolicy()).map { it.key.content }
        assertEquals(listOf(m2, movie), ids)
        val child = Profile(a, "K", ProfileRole.Child)
        assertEquals(listOf(movie), ContinueWatching.list(store, child, ParentalPolicy(allowed = setOf(movie))).map { it.key.content })
    }

    @Test fun `entries under fifteen seconds are not offered`() {
        val s = writer.begin(a, movie); writer.onSample(sample(s, 10_000)); writer.end()
        assertTrue(ContinueWatching.list(store, Profile(a, "A", ProfileRole.Administrator), ParentalPolicy()).isEmpty())
    }
}
