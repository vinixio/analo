package app.analo.android

import app.analo.domain.catalog.Category

/**
 * Supplies the profile-authorized catalog. Debug builds provide synthetic fixtures; release builds
 * provide none until real provider adapters exist (PRD F01, Milestone 4).
 * Implemented per build type: see src/debug and src/release.
 */
fun interface CatalogProvider {
    fun categories(): List<Category>
}
