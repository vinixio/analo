package app.analo.android

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId

/** Debug builds use imaginary, synthetic channels only: no real titles, URLs or artwork. */
fun defaultCatalogProvider(): CatalogProvider = CatalogProvider { SyntheticFixtures.categories }

object SyntheticFixtures {
    private fun channels(prefix: String, names: List<String>, firstNumber: Int) =
        names.mapIndexed { i, name -> Channel(ContentId("$prefix-$i"), firstNumber + i, name) }

    val categories: List<Category> = listOf(
        Category(CategoryId("news"), "News", channels("news", listOf("Harbor News", "Daily Brief", "World Desk"), 1)),
        Category(CategoryId("family"), "Family", channels("family", listOf("Sunny Kids", "Story Time", "Home Cooking", "Garden Hour"), 10)),
        Category(CategoryId("sports"), "Sports", channels("sports", listOf("Court One", "Trail & Field"), 20)),
        Category(CategoryId("empty"), "Empty", emptyList()),
        Category(CategoryId("music"), "Music", channels("music", listOf("Vinyl Hour", "Evening Jazz", "Indie Radio"), 30)),
    )
}
