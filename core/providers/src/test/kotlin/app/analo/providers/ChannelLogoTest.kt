package app.analo.providers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChannelLogoTest {
    @Test
    fun m3uKeepsOnlyHttpLogos() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="a" tvg-logo="https://img.example/a.png" group-title="G",A
            https://example.test/a.m3u8
            #EXTINF:-1 tvg-id="b" tvg-logo="file:///sdcard/b.png" group-title="G",B
            https://example.test/b.m3u8
            #EXTINF:-1 tvg-id="c" group-title="G",C
            https://example.test/c.m3u8
        """.trimIndent()
        val channels = M3uParser.parse(m3u).categories.single().channels
        assertEquals("https://img.example/a.png", channels[0].logo)
        assertNull(channels[1].logo)
        assertNull(channels[2].logo)
    }
}
