package app.analo.providers

import app.analo.domain.catalog.ContentId
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ProvidersTest {
    private val m3u = """
        #EXTM3U
        #EXTINF:-1 tvg-id="harbor" tvg-chno="5" group-title="News",Harbor News
        https://example.test/a.m3u8?token=SECRET
        #EXTINF:-1 group-title="News",Daily Brief
        https://example.test/b.m3u8
        #EXTINF:-1,Loose Channel
        https://example.test/c.m3u8
        #EXTINF:-1 group-title="News",Daily Brief
        https://example.test/d.m3u8
        #EXTINF:-1,Bad scheme
        javascript:alert(1)
    """.trimIndent()

    @Test fun `m3u groups channels and keeps identity independent of the url`() {
        val catalog = M3uParser.parse(m3u)
        assertEquals(listOf("News", "Uncategorized"), catalog.categories.map { it.name })
        val news = catalog.categories.first().channels
        assertEquals(3, news.size)
        assertEquals(5, news.first().number)
        val changed = M3uParser.parse(m3u.replace("a.m3u8?token=SECRET", "rotated.m3u8?token=OTHER"))
        assertEquals(news.map { it.id }, changed.categories.first().channels.map { it.id })
        assertNotEquals(news[1].id, news[2].id) // duplicate names get distinct ids
        assertEquals("https://example.test/a.m3u8?token=SECRET", catalog.locatorFor(news.first().id))
        assertFalse(catalog.toString().contains("SECRET"))
        assertEquals(4, catalog.categories.sumOf { it.channels.size }) // 3 news + 1 loose
    }

    private fun xtream(
        streams: String,
        cats: String = """[{"category_id":"1","category_name":"News"}]""",
        vodCats: String = "[]",
        vodStreams: String = "[]",
    ) =
        HttpFetcher { url ->
            when {
                "get_live_categories" in url -> cats
                "get_live_streams" in url -> streams
                "get_vod_categories" in url -> vodCats
                "get_vod_streams" in url -> vodStreams
                else -> error("unexpected")
            }
        }

    private val config = SourceConfig.XtreamCodes("http://host:8080/", "us er", "p@ss")

    @Test fun `xtream imports live channels with encoded locators`() = runTest {
        val streams = """[{"num":1,"name":"Harbor","stream_id":42,"category_id":"1"},{"name":"X","stream_id":"7","category_id":2}]"""
        val result = CatalogImporter(xtream(streams)).import(config).getOrThrow()
        assertEquals(listOf("News", "Uncategorized"), result.categories.map { it.name })
        assertEquals("http://host:8080/live/us%20er/p%40ss/42.m3u8", result.locatorFor(ContentId("xt:live:42")))
    }

    @Test fun `failures map to localizable reasons and keep secrets out`() = runTest {
        suspend fun reason(f: HttpFetcher, c: SourceConfig = config) =
            (CatalogImporter(f).import(c).exceptionOrNull() as ImportFailure)
        assertEquals(ImportFailureReason.Unauthorized, reason(xtream("""{"user_info":{"auth":0}}""", "{}")).reason)
        assertEquals(ImportFailureReason.Network, reason({ throw IOException("down") }).reason)
        assertEquals(ImportFailureReason.Unauthorized, reason({ throw HttpStatusException(401) }).reason)
        assertEquals(ImportFailureReason.Malformed, reason({ "not json" }).reason)
        assertEquals(ImportFailureReason.Empty, reason(xtream("[]")).reason)
        assertEquals(ImportFailureReason.InvalidConfig, reason({ "" }, SourceConfig.M3uPlaylist("nope")).reason)
        assertTrue(CatalogImporter({ m3u }).import(SourceConfig.M3uPlaylist("https://h/x.m3u")).isSuccess)
    }

    @Test fun `xtream imports movies with stable ids and keeps live when vod fails`() = runTest {
        val live = """[{"num":1,"name":"Harbor","stream_id":42,"category_id":"1"}]"""
        val vod = """[{"name":"Lighthouse","stream_id":9,"category_id":"5","container_extension":"mkv","duration_secs":"5400","year":"1999"}]"""
        val result = CatalogImporter(xtream(live, vodCats = """[{"category_id":"5","category_name":"Drama"}]""", vodStreams = vod))
            .import(config).getOrThrow()
        val movie = result.movies.single().movies.single()
        assertEquals(ContentId("xt:vod:9"), movie.id)
        assertEquals(5_400_000L, movie.durationMs)
        assertEquals("Drama", result.movies.single().name)
        assertEquals("http://host:8080/movie/us%20er/p%40ss/9.mkv", result.locatorFor(movie.id))
        assertFalse(result.toString().contains("p@ss"))
        // A failing VOD endpoint must not break live import.
        val broken = HttpFetcher { url -> if ("vod" in url) throw IOException("x") else xtream(live).get(url) }
        assertTrue(CatalogImporter(broken).import(config).getOrThrow().movies.isEmpty())
    }

    @Test fun `an item injected by a refresh is invisible to a restricted profile until reviewed`() = runTest {
        val before = """[{"num":1,"name":"Harbor","stream_id":42,"category_id":"1"}]"""
        val after = """[{"num":1,"name":"Harbor","stream_id":42,"category_id":"1"},{"num":2,"name":"Unreviewed","stream_id":43,"category_id":"1"}]"""
        val child = app.analo.domain.profile.Profile(app.analo.domain.profile.ProfileId("kid"), "Kid", app.analo.domain.profile.ProfileRole.Child)
        val first = CatalogImporter(xtream(before)).import(config).getOrThrow()
        // The parent reviews the first import and approves everything in it.
        val approved = app.analo.domain.profile.PolicyEditor.setVisible(
            child, app.analo.domain.profile.ParentalPolicy(), first.categories.flatMap { c -> c.channels.map { it.id } }, true,
        )
        val refreshed = CatalogImporter(xtream(after)).import(config).getOrThrow()
        val visible = app.analo.domain.profile.Authorization.filter(child, approved, refreshed.categories).flatMap { it.channels }
        assertEquals(listOf("Harbor"), visible.map { it.name })
        // Identity is stable across the refresh, so the earlier approval still applies.
        assertEquals(ContentId("xt:live:42"), visible.single().id)
    }
}
