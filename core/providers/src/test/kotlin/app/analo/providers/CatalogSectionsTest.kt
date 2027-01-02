package app.analo.providers

import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CatalogSectionsTest {
    private val config = SourceConfig.XtreamCodes("http://example.invalid", "user", "password")

    private fun import(broken: Boolean): ImportedCatalog = runBlocking {
        CatalogImporter { url ->
            when {
                "get_live_categories" in url -> """[{"category_id":"1","category_name":"Live"}]"""
                "get_live_streams" in url -> """[{"stream_id":1,"name":"One","category_id":"1"}]"""
                broken && "get_vod" in url -> throw IOException("timeout")
                broken -> """{"error":"busy"}"""
                "categories" in url -> """[{"category_id":"2","category_name":"Stories"}]"""
                "get_vod_streams" in url -> """[{"stream_id":7,"name":"Film","category_id":"2"}]"""
                else -> """[{"series_id":9,"name":"Show","category_id":"2"}]"""
            }
        }.import(config).getOrThrow()
    }

    @Test
    fun failedSectionsAreMarkedAndTakenFromThePreviousImport() {
        val good = import(broken = false)
        val partial = import(broken = true)
        assertNotNull(partial.moviesError)
        assertNotNull(partial.seriesError)
        assertTrue(partial.loses(good))

        val merged = partial.keepingFrom(good)
        assertEquals(good.movies, merged.movies)
        assertEquals(good.series, merged.series)
        val movie = good.movies.first().movies.first().id
        assertEquals(good.locatorFor(movie), merged.locatorFor(movie))
    }

    @Test
    fun aGoodImportReplacesEverything() {
        val good = import(broken = false)
        assertNull(good.moviesError)
        assertNull(good.seriesError)
        assertFalse(good.loses(import(broken = false)))
    }
}
