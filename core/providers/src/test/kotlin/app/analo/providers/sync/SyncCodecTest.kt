package app.analo.providers.sync

import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.StartScreen
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ProgressStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncCodecTest {
    private val pid = ProfileId("p1")

    @Test fun `profile round trips and encoding is deterministic`() {
        val profile = Profile(pid, "Samu", ProfileRole.Child, 3)
        val a = ParentalPolicy(setOf(ContentId("xt:vod:2"), ContentId("xt:vod:1")), setOf(ContentId("xt:vod:9")))
        val b = ParentalPolicy(setOf(ContentId("xt:vod:1"), ContentId("xt:vod:2")), setOf(ContentId("xt:vod:9")))
        assertEquals(SyncCodec.encodeProfile(profile, a), SyncCodec.encodeProfile(profile, b))
        val (p, pol) = assertNotNull(SyncCodec.decodeProfile(pid, SyncCodec.encodeProfile(profile, a)))
        assertEquals(profile, p)
        assertEquals(a, pol)
    }

    @Test fun `start screen round trips and defaults to live when absent or unknown`() {
        val movies = Profile(pid, "Mum", ProfileRole.Standard, 1, StartScreen.Movies)
        assertEquals(StartScreen.Movies, assertNotNull(SyncCodec.decodeProfile(pid, SyncCodec.encodeProfile(movies, ParentalPolicy()))).first.startScreen)
        assertEquals(StartScreen.Live, assertNotNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Standard"}""")).first.startScreen)
        assertEquals(StartScreen.Live, assertNotNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Standard","start":"Nowhere"}""")).first.startScreen)
    }

    @Test fun `profile decoding rejects bad input and clamps avatar and name`() {
        assertNull(SyncCodec.decodeProfile(pid, "not json"))
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"","role":"Child"}"""))
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Root"}"""))
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Child","allowed":[1]}"""))
        val p = assertNotNull(SyncCodec.decodeProfile(pid, """{"name":"  ${"x".repeat(80)}  ","role":"Standard","avatar":99}""")).first
        assertEquals(24, p.name.length)
        assertEquals(0, p.avatar)
    }

    @Test fun `a malformed policy list rejects the record instead of dropping restrictions`() {
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Child","denied":"x"}"""))
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Child","denied":{}}"""))
        assertNotNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Child"}"""))
    }

    @Test fun `policy lists are bounded`() {
        val ids = (1..SyncCodec.MAX_POLICY_IDS + 1).joinToString(",") { "\"xt:$it\"" }
        assertNull(SyncCodec.decodeProfile(pid, """{"name":"A","role":"Child","allowed":[$ids]}"""))
    }

    @Test fun `favorites keep order and are bounded`() {
        val f = Favorites(listOf(ContentId("b"), ContentId("a")))
        assertEquals(f, SyncCodec.decodeFavorites(SyncCodec.encodeFavorites(f)))
        assertNull(SyncCodec.decodeFavorites("[" + (1..Favorites.MAX_FAVORITES + 1).joinToString(",") { "\"x$it\"" } + "]"))
        assertNull(SyncCodec.decodeFavorites("""["a",3]"""))
        assertEquals(Favorites(listOf(ContentId("a"))), SyncCodec.decodeFavorites("""["a","a"]"""))
    }

    @Test fun `media preferences round trip with nulls`() {
        val m = MediaPreferences("es", null)
        assertEquals(m, SyncCodec.decodeMedia(SyncCodec.encodeMedia(m)))
        assertNull(SyncCodec.decodeMedia("""{"audio":"${"x".repeat(40)}"}"""))
        assertTrue(SyncCodec.isDefault(MediaPreferences()))
    }

    @Test fun `progress round trips and exposes its intrinsic version`() {
        val key = ProgressKey(pid, ContentId("xt:vod:7"))
        val p = PlaybackProgress(key, 5_000, 9_000, 100_000, ProgressStatus.InProgress, 1_234_567, hidden = true)
        val raw = SyncCodec.encodeProgress(p)
        assertEquals(p, SyncCodec.decodeProgress(key, raw))
        assertEquals(1_234_567L, SyncCodec.versionOf(SyncCodec.progressKey(key), raw))
        assertNull(SyncCodec.versionOf(SyncCodec.favoritesKey(pid), raw))
        assertNull(SyncCodec.decodeProgress(key, """{"pos":-1,"max":1,"dur":null,"done":false,"last":1,"hidden":false}"""))
    }

    @Test fun `progress keys parse back`() {
        val key = ProgressKey(pid, ContentId("xt:vod:7"))
        assertEquals(key, SyncCodec.parseProgressKey(SyncCodec.progressKey(key)))
        assertNull(SyncCodec.parseProgressKey(SyncCodec.favoritesKey(pid)))
    }
}
