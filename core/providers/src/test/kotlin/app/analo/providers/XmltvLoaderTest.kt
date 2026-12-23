package app.analo.providers

import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.test.runTest
import java.io.Reader
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XmltvLoaderTest {
    private val xtream = SourceConfig.XtreamCodes("https://host.example:8080/", "us er", "p&ss")

    @Test fun `custom url wins, xtream derives xmltv, m3u has none`() {
        assertEquals("https://g.example/x.xml", XmltvLoader.effectiveUrl(" https://g.example/x.xml ", xtream))
        assertEquals("https://host.example:8080/xmltv.php?username=us+er&password=p%26ss", XmltvLoader.effectiveUrl(null, xtream))
        assertEquals("https://host.example:8080/xmltv.php?username=us+er&password=p%26ss", XmltvLoader.effectiveUrl("  ", xtream))
        assertNull(XmltvLoader.effectiveUrl(null, SourceConfig.M3uPlaylist("https://m.example/list.m3u")))
        assertNull(XmltvLoader.effectiveUrl(null, null))
    }

    @Test fun `url validation accepts only http and https with a host`() {
        assertTrue(XmltvLoader.isValidUrl("http://a.example/x"))
        assertTrue(!XmltvLoader.isValidUrl("ftp://a.example/x"))
        assertTrue(!XmltvLoader.isValidUrl("not a url"))
        assertTrue(!XmltvLoader.isValidUrl("https://"))
    }

    @Test fun `loader maps guide ids to channels and ignores channels without one`() = runTest {
        val now = XmltvParser.time("20261222120000 +0000")!!
        val xml = """<tv><programme start="20261222120000 +0000" stop="20261222130000 +0000" channel="g1"><title>Show</title></programme></tv>"""
        val streams = object : StreamFetcher {
            override suspend fun <T> open(url: String, block: (Reader) -> T): T = block(StringReader(xml))
        }
        val channels = listOf(
            Channel(ContentId("xt:live:1"), 1, "One", "g1"),
            Channel(ContentId("xt:live:2"), 2, "Two", null),
        )
        val result = XmltvLoader(streams).load("https://x", channels, now)
        assertEquals(listOf(ContentId("xt:live:1")), result.guide.byChannel.keys.toList())
    }
}
