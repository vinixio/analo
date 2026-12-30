package app.analo.domain.analog

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class AnalogNavigationTest {
    private fun ch(id: String) = Channel(ContentId(id), null, id)
    private fun cat(id: String, vararg channels: String) =
        Category(CategoryId(id), id, channels.map(::ch))

    private val news = cat("news", "n1", "n2", "n3")
    private val kids = cat("kids", "k1", "k2")
    private val empty = cat("empty")

    @Test
    fun `I05b picking from the list tunes within the chosen category only`() {
        val favorites = cat("fav", "n2")
        val s = AnalogState.initial(listOf(favorites, news, kids))
        val picked = s.withChannelIn(CategoryId("news"), ContentId("n2"))
        assertEquals("news", picked.categoryId?.value)
        assertEquals("n2", picked.channelId?.value)
        assertSame(s, s.withChannelIn(CategoryId("news"), ContentId("k1")))
        assertSame(s, s.withChannelIn(CategoryId("hidden"), ContentId("n2")))
    }

    @Test
    fun `I01 up and down move within category`() {
        var s = AnalogState.initial(listOf(news, kids))
        assertEquals("n1", s.channelId?.value)
        s = s.reduce(AnalogAction.NextChannel)
        assertEquals("n2", s.channelId?.value)
        s = s.reduce(AnalogAction.PreviousChannel)
        assertEquals("n1", s.channelId?.value)
    }

    @Test
    fun `I02 category switch restores last channel`() {
        var s = AnalogState.initial(listOf(news, kids))
        s = s.reduce(AnalogAction.NextChannel).reduce(AnalogAction.NextChannel) // n3
        s = s.reduce(AnalogAction.NextCategory)
        assertEquals("k1", s.channelId?.value)
        s = s.reduce(AnalogAction.PreviousCategory)
        assertEquals("n3", s.channelId?.value)
    }

    @Test
    fun `I03 wraparound at edges`() {
        val s = AnalogState.initial(listOf(news, kids))
        assertEquals("n3", s.reduce(AnalogAction.PreviousChannel).channelId?.value)
        assertEquals("kids", s.reduce(AnalogAction.PreviousCategory).categoryId?.value)
    }

    @Test
    fun `I03 no wraparound stays at edge`() {
        val s = AnalogState.initial(listOf(news, kids), wraparound = false)
        assertSame(s, s.reduce(AnalogAction.PreviousChannel))
        assertSame(s, s.reduce(AnalogAction.PreviousCategory))
    }

    @Test
    fun `I03 empty categories are skipped and single item does not retune`() {
        val s = AnalogState.initial(listOf(news, empty, kids))
        assertEquals("kids", s.reduce(AnalogAction.NextCategory).categoryId?.value)
        val single = AnalogState.initial(listOf(cat("one", "a")))
        assertSame(single, single.reduce(AnalogAction.NextChannel))
        assertSame(single, single.reduce(AnalogAction.NextCategory))
    }

    @Test
    fun `no authorized channels yields safe empty state`() {
        val s = AnalogState.initial(listOf(empty))
        assertNull(s.categoryId)
        assertNull(s.channelId)
        assertSame(s, s.reduce(AnalogAction.NextChannel))
    }

    @Test
    fun `normalizing after catalog change drops removed channel`() {
        var s = AnalogState.initial(listOf(news, kids)).reduce(AnalogAction.NextChannel) // n2
        s = s.copy(categories = listOf(cat("news", "n1", "n3"), kids)).normalized()
        assertEquals("n1", s.channelId?.value)
    }
}

class AnalogRestoreTest {
    private fun cat(id: String, vararg ch: String) =
        Category(CategoryId(id), id, ch.map { Channel(ContentId(it), null, it) })

    @Test
    fun `restores remembered selection and falls back when it vanished`() {
        val base = AnalogState.initial(listOf(cat("a", "a1", "a2"), cat("b", "b1", "b2")))
        val ok = base.restored(CategoryId("b"), ContentId("b2"), mapOf(CategoryId("a") to ContentId("a2")))
        assertEquals("b2", ok.channelId?.value)
        assertEquals("a2", ok.reduce(AnalogAction.PreviousCategory).channelId?.value)
        val gone = base.restored(CategoryId("zzz"), ContentId("nope"), emptyMap())
        assertEquals("a1", gone.channelId?.value)
    }
}
