package app.analo.android

import app.analo.providers.ImportedCatalog

/** Release builds ship no bundled content. */
fun fallbackCatalog(): ImportedCatalog = ImportedCatalog.Empty
