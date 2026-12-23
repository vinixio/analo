package app.analo.android

import app.analo.providers.ImportedCatalog

/** Release builds ship no bundled content. */
@Suppress("UNUSED_PARAMETER")
fun fallbackCatalog(context: android.content.Context): ImportedCatalog = ImportedCatalog.Empty
