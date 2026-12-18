package app.analo.android

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.providers.ImportedCatalog

/**
 * Debug-only fixture: imaginary channel names mapped onto public HLS developer test streams
 * (Apple bipbop, Mux test stream). No real channels, credentials or commercial media.
 */
fun fallbackCatalog(): ImportedCatalog {
    val streams = listOf(
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8",
        "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
    )
    val locators = HashMap<ContentId, String>()
    var n = 0
    fun cat(id: String, name: String, first: Int, vararg names: String) = Category(
        CategoryId(id), name,
        names.mapIndexed { i, ch ->
            Channel(ContentId("$id-$i"), first + i, ch).also { locators[it.id] = streams[n++ % streams.size] }
        },
    )
    val categories = listOf(
        cat("news", "News", 1, "Harbor News", "Daily Brief", "World Desk"),
        cat("family", "Family", 10, "Sunny Kids", "Story Time", "Home Cooking"),
        Category(CategoryId("empty"), "Empty", emptyList()),
        cat("music", "Music", 30, "Vinyl Hour", "Evening Jazz"),
    )
    return ImportedCatalog(categories, locators)
}
