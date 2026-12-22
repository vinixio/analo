package app.analo.providers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XtreamInfoTest {
    private fun parse(json: String) = XtreamInfo.parse(Json.parseToJsonElement(json) as JsonObject)

    @Test fun `reads the common vod fields`() {
        val info = parse(
            """{"plot":"A story.","cast":"A, B","director":"D","genre":"Drama","country":"US","releasedate":"1951-01-01",
              "duration_secs":"4979","rating":"7.5","backdrop_path":["https://img.example/b1.jpg","https://img.example/b1.jpg","ftp://bad"],
              "cover_big":"https://img.example/c.jpg"}""",
        )
        assertEquals("A story.", info.plot)
        assertEquals("A, B", info.cast)
        assertEquals("D", info.director)
        assertEquals(4_979_000L, info.durationMs)
        assertEquals(7.5, info.rating)
        assertEquals(listOf("https://img.example/b1.jpg"), info.backdrops)
        assertEquals("https://img.example/c.jpg", info.cover)
    }

    @Test fun `blank, missing or odd values are dropped`() {
        val info = parse("""{"plot":"  ","cast":"","rating":"0","duration_secs":"abc","backdrop_path":"","cover_big":"javascript:x"}""")
        assertTrue(info.isEmpty)
    }

    @Test fun `backdrop may be a single string and rating may use a comma or a five-based scale`() {
        assertEquals(listOf("https://i.example/x.jpg"), parse("""{"backdrop_path":"https://i.example/x.jpg"}""").backdrops)
        assertEquals(8.2, parse("""{"rating":"8,2"}""").rating)
        assertEquals(8.0, parse("""{"rating_5based":4}""").rating)
        assertNull(parse("""{"rating":"11"}""").rating)
    }

    @Test fun `null info yields empty`() {
        assertTrue(XtreamInfo.parse(null).isEmpty)
    }
}
