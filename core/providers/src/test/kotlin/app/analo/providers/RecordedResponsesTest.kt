package app.analo.providers

import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecordedResponsesTest {
    private val playlist = SourceConfig.M3uPlaylist("http://example.test/list.m3u")

    private fun m3u(name: String) = "#EXTM3U\n#EXTINF:-1 group-title=\"Ñandú\",$name\nhttp://example.test/$name.ts\n"

    private suspend fun record(body: String): Pair<ImportedCatalog, ByteArray> {
        val recorded = RecordedResponses()
        val catalog = CatalogImporter(recorded.recording { body }).import(playlist).getOrThrow()
        return catalog to recorded.toBytes()
    }

    @Test
    fun replayRebuildsTheSameCatalogWithoutTheNetwork() = runTest {
        val (original, bytes) = record(m3u("Uno"))
        val replayed = CatalogImporter(RecordedResponses.fromBytes(bytes).replaying()).import(playlist).getOrThrow()
        assertTrue(replayed.sameContentAs(original))
    }

    @Test
    fun aChangedResponseIsADifferentCatalog() = runTest {
        assertFalse(record(m3u("Uno")).first.sameContentAs(record(m3u("Dos")).first))
    }

    @Test
    fun anUnrecordedRequestFails() = runTest {
        assertFailsWith<IOException> { RecordedResponses().replaying().get("http://example.test/other") }
    }

    @Test
    fun truncatedDataIsRejected() = runTest {
        val bytes = record(m3u("Uno")).second
        assertFailsWith<IOException> { RecordedResponses.fromBytes(bytes.copyOf(bytes.size - 3)) }
    }
}
