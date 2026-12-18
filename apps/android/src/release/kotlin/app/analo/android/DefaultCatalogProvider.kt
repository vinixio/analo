package app.analo.android

/** Release builds ship no bundled content. */
fun defaultCatalogProvider(): CatalogProvider = CatalogProvider { emptyList() }
