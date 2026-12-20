package app.analo.providers

import app.analo.domain.catalog.ContentId
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EpgTest {
    private val config = SourceConfig.XtreamCodes("http://host:8080/", "us er", "p@ss")
    private val now = 1_700_000_000L // seconds
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    private fun body(vararg entries: Triple<String, Long, Long>) = entries.joinToString(",", """{"epg_listings":[""", "]}") { (t, s, e) ->
        """{"id":"1","title":"${b64(t)}","description":"${b64("About $t")}","start_timestamp":"$s","stop_timestamp":"$e"}"""
    }

    @Test fun `short epg decodes base64 and timestamps`() = runTest {
        val urls = mutableListOf<String>()
        val importer = CatalogImporter { url ->
            urls += url
            body(Triple("Noticias ñ", now - 600, now + 1800), Triple("Film", now + 1800, now + 5400))
        }
        val guide = importer.loadEpg(config, listOf(ContentId("xt:live:7")), now * 1000)
        val nn = guide.nowNext(ContentId("xt:live:7"), now * 1000)
        assertEquals("Noticias ñ", nn.now?.title)
        assertEquals("About Noticias ñ", nn.now?.description)
        assertEquals("Film", nn.next?.title)
        assertTrue("action=get_short_epg" in urls.single() && "stream_id=7" in urls.single())
    }

    @Test fun `failures and malformed bodies yield no guide`() = runTest {
        val ids = listOf(ContentId("xt:live:1"), ContentId("xt:live:2"), ContentId("xt:live:3"))
        val importer = CatalogImporter { url ->
            when {
                "stream_id=1" in url -> throw IOException("boom")
                "stream_id=2" in url -> "not json"
                else -> """{"epg_listings":"oops"}"""
            }
        }
        assertTrue(importer.loadEpg(config, ids, now * 1000).byChannel.isEmpty())
    }

    @Test fun `one failing channel does not drop the others`() = runTest {
        val importer = CatalogImporter { url ->
            if ("stream_id=1" in url) throw HttpStatusException(500) else body(Triple("Ok", now - 60, now + 600))
        }
        val guide = importer.loadEpg(config, listOf(ContentId("xt:live:1"), ContentId("xt:live:2")), now * 1000)
        assertEquals(setOf(ContentId("xt:live:2")), guide.byChannel.keys)
    }

    @Test fun `m3u sources and foreign ids have no guide and make no request`() = runTest {
        val importer = CatalogImporter { error("must not fetch") }
        assertTrue(importer.loadEpg(SourceConfig.M3uPlaylist("https://example.test/a.m3u"), listOf(ContentId("m3u:x")), 0).byChannel.isEmpty())
        assertTrue(importer.loadEpg(config, listOf(ContentId("m3u:x")), 0).byChannel.isEmpty())
    }

    @Test fun `unencoded text is kept and bad entries are skipped`() {
        val raw = """{"epg_listings":[{"title":"Plain Show!","start_timestamp":"$now","stop_timestamp":"${now + 60}"},{"title":"x"}]}"""
        val list = XtreamEpg.parse(raw, ContentId("xt:live:1"), now * 1000)
        assertEquals(listOf("Plain Show!"), list.map { it.title })
    }
}
