package app.analo.android

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.Season
import app.analo.domain.catalog.Series
import app.analo.domain.catalog.SeriesCategory
import app.analo.domain.catalog.SeriesDetail
import app.analo.providers.ImportedCatalog

/**
 * Debug-only fixture: imaginary channel names mapped onto public HLS developer test streams
 * (Apple bipbop, Mux test stream). No real channels, credentials or commercial media.
 */
fun fallbackCatalog(context: android.content.Context): ImportedCatalog {
    // Opt-in for developers: `adb shell run-as app.analo.dev touch files/demo`. Without it the app behaves like a release build.
    if (!java.io.File(context.filesDir, "demo").exists()) return ImportedCatalog.Empty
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
            Channel(ContentId("$id-$i"), first + i, ch, epgId = "$id-$i").also { locators[it.id] = streams[n++ % streams.size] }
        },
    )
    val categories = listOf(
        cat("news", "News", 1, "Harbor News", "Daily Brief", "World Desk"),
        cat("family", "Family", 10, "Sunny Kids", "Story Time", "Home Cooking"),
        Category(CategoryId("empty"), "Empty", emptyList()),
        cat("music", "Music", 30, "Vinyl Hour", "Evening Jazz"),
    )
    // Synthetic series: imaginary titles over the same public test streams.
    val seriesId = ContentId("xt:series:fixture")
    val episodes = (1..4).map { n ->
        Episode(ContentId("xt:episode:fixture-$n"), seriesId, if (n <= 2) 1 else 2, if (n <= 2) n else n - 2, "Fixture episode $n", null)
            .also { locators[it.id] = streams[n % streams.size] }
    }
    val series = Series(seriesId, "Harbor Tales")
    val detail = SeriesDetail(series, episodes.groupBy { it.seasonNumber }.map { (n, list) -> Season(n, list) })
    return ImportedCatalog(
        categories, locators,
        series = listOf(SeriesCategory(CategoryId("fixture-series"), "Drama", listOf(series))),
        seriesDetails = mapOf(seriesId to detail),
    )
}
