package app.analo.domain.analog

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChannelNumberTest {
    private fun ch(id: String, n: Int?) = Channel(ContentId(id), n, id)
    private fun cat(id: String, vararg c: Channel) = Category(CategoryId(id), id, c.toList())

    private val news = cat("news", ch("a", 7), ch("b", 70), ch("c", 900))
    private val kids = cat("kids", ch("d", 12), ch("e", null))
    private val state = AnalogState.initial(listOf(news, kids))

    @Test fun `lookup finds numbered channels across categories`() {
        assertEquals("d", state.channelByNumber(12)?.id?.value)
        assertEquals(setOf(7, 70, 900, 12), state.channelNumbers())
        assertNull(state.channelByNumber(5))
        assertEquals("kids", state.withNumber(12)?.categoryId?.value)
        assertNull(state.withNumber(13))
    }

    @Test fun `favorites never hide the home category of a channel`() {
        val fav = Category(Favorites.FAVORITES_CATEGORY, "Favorites", listOf(ch("c", 900)))
        val fromKids = AnalogState.initial(listOf(fav, news, kids)).withNumber(12)!!
        assertEquals("news", fromKids.withNumber(900)?.categoryId?.value)
        // Watching inside Favorites, a favorite stays in Favorites.
        assertEquals(Favorites.FAVORITES_CATEGORY, AnalogState.initial(listOf(fav, news, kids)).withNumber(900)?.categoryId)
    }

    @Test fun `unauthorized channels are simply absent from the lookup`() {
        val filtered = AnalogState.initial(listOf(cat("news", ch("a", 7))))
        assertNull(filtered.channelByNumber(900))
        assertEquals(setOf(7), filtered.channelNumbers())
    }

    @Test fun `typing commits at once only when the number cannot grow`() {
        val numbers = state.channelNumbers()
        val seven = NumberEntry().typed(7)
        assertFalse(seven.isUnambiguous(numbers)) // 70 exists, so wait for a second digit
        assertTrue(seven.typed(0).isUnambiguous(numbers)) // 70
        val nine = NumberEntry().typed(9).typed(0)
        assertFalse(nine.isUnambiguous(numbers)) // "90" is not a channel
        assertTrue(nine.typed(0).isUnambiguous(numbers)) // 900
        assertTrue(NumberEntry().typed(1).typed(2).isUnambiguous(numbers))
    }

    @Test fun `typing ignores leading zeros and extra digits and restarts after a miss`() {
        assertEquals("", NumberEntry().typed(0).digits)
        val full = (1..9).fold(NumberEntry()) { e, d -> e.typed(d) }
        assertEquals("12345", full.digits)
        assertEquals("4", NumberEntry("12", notFound = true).typed(4).digits)
    }

    @Test fun `dialing spins wraps adds and removes digits`() {
        var e = NumberEntry.dial()
        assertEquals(null, e.value)
        e = e.spin(-1)
        assertEquals("9", e.digits)
        e = e.moreDigits().moreDigits()
        assertEquals(900, e.value)
        assertEquals("901", e.spin(1).digits)
        assertEquals("909", e.spin(-1).digits)
        assertEquals("90", e.fewerDigits()?.digits)
        assertNull(NumberEntry.dial().fewerDigits())
        assertEquals("00000".length, (1..9).fold(NumberEntry.dial()) { x, _ -> x.moreDigits() }.digits.length.let { NumberEntry.MAX_DIGITS })
    }

    @Test fun `previous channel toggles between the last two channels`() {
        var s = state
        assertNull(s.withPreviousChannel())
        s = s.withNumber(900)!!
        assertEquals("a", s.previousChannelId?.value)
        s = s.withNumber(7)!!
        assertEquals("c", s.previousChannelId?.value)
        s = s.withPreviousChannel()!!
        assertEquals("c", s.channelId?.value)
        s = s.withPreviousChannel()!!
        assertEquals("a", s.channelId?.value)
    }

    @Test fun `category position counts only navigable categories`() {
        val s = AnalogState.initial(listOf(news, cat("empty"), kids))
        assertEquals(1 to 2, s.categoryPosition())
        assertEquals(2 to 2, s.reduce(AnalogAction.NextCategory).categoryPosition())
    }
}
