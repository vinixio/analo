package app.analo.domain.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TitleSearchTest {
    private val search = TitleSearch(listOf("El último río", "Niño del Río", "Río Bravo", "Sombrío", "La montaña")) { it }

    @Test
    fun ignoresAccentsCaseAndPunctuation() {
        assertEquals(listOf("La montaña"), search.find("MONTANA"))
        assertEquals("nino rio", searchKey("¡Niño, Río!"))
    }

    @Test
    fun ranksTitleStartThenWordStartThenSubstring() {
        assertEquals(listOf("Río Bravo", "El último río", "Niño del Río", "Sombrío"), search.find("rio"))
    }

    @Test
    fun requiresEveryWordInAnyOrder() {
        assertEquals(listOf("Niño del Río"), search.find("rio nino"))
        assertTrue(search.find("rio montana").isEmpty())
    }

    @Test
    fun shortOrBlankQueriesReturnNothing() {
        assertTrue(search.find("").isEmpty())
        assertTrue(search.find(" r ").isEmpty())
        assertTrue(search.find("!!").isEmpty())
    }

    @Test
    fun limitsResults() {
        assertEquals(2, search.find("rio", limit = 2).size)
    }
}
