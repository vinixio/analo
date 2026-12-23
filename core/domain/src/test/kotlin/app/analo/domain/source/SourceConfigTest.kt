package app.analo.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceConfigTest {
    @Test fun `m3u requires an http or https url`() {
        assertTrue(SourceValidator.validate(SourceConfig.M3uPlaylist("https://example.com/list.m3u")).isEmpty())
        assertEquals(listOf(SourceIssue.InvalidUrl), SourceValidator.validate(SourceConfig.M3uPlaylist("file:///x")))
        assertEquals(listOf(SourceIssue.InvalidUrl), SourceValidator.validate(SourceConfig.M3uPlaylist("")))
    }

    @Test fun `xtream requires server username and password`() {
        val issues = SourceValidator.validate(SourceConfig.XtreamCodes("nonsense", " ", ""))
        assertEquals(setOf(SourceIssue.InvalidUrl, SourceIssue.MissingUsername, SourceIssue.MissingPassword), issues.toSet())
    }

    @Test fun `toString never leaks secrets`() {
        val x = SourceConfig.XtreamCodes("http://host:8080/", "user1", "s3cret").toString()
        val m = SourceConfig.M3uPlaylist("https://host/get.php?token=abc123").toString()
        assertFalse("s3cret" in x || "user1" in x)
        assertFalse("abc123" in m || "get.php" in m)
        assertEquals("M3uPlaylist(https://host)", m)
    }
}
