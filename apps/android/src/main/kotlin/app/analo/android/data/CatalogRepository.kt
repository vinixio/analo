package app.analo.android.data

import app.analo.domain.catalog.ContentId
import app.analo.domain.source.SourceConfig
import app.analo.providers.CatalogImporter
import app.analo.providers.ImportFailure
import app.analo.providers.ImportFailureReason
import app.analo.providers.ImportedCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What the UI may know about the catalog. Never contains stream URLs. */
data class CatalogSnapshot(
    val catalog: ImportedCatalog = ImportedCatalog.Empty,
    val hasSource: Boolean = false,
    val loading: Boolean = true,
    /** Last refresh failed; [catalog] still holds the previous good import (PRD F01). */
    val error: ImportFailureReason? = null,
    val revision: Int = 0,
)

class CatalogRepository(
    private val store: SourceStore,
    private val importer: CatalogImporter,
    private val fallback: () -> ImportedCatalog,
) {
    private val _snapshot = MutableStateFlow(CatalogSnapshot())
    val snapshot: StateFlow<CatalogSnapshot> = _snapshot

    val savedSource: SourceConfig? get() = store.load()

    /** Loads the saved source, or the build's fallback catalog (debug fixtures; empty in release). */
    suspend fun refresh() {
        val config = store.load()
        if (config == null) {
            _snapshot.update { CatalogSnapshot(fallback(), hasSource = false, loading = false, revision = it.revision + 1) }
            return
        }
        _snapshot.update { it.copy(loading = true, hasSource = true, error = null) }
        importer.import(config)
            .onSuccess { c -> _snapshot.update { CatalogSnapshot(c, true, false, null, it.revision + 1) } }
            .onFailure { e -> _snapshot.update { it.copy(loading = false, error = reasonOf(e)) } }
    }

    /** Validates by importing first, and replaces the saved source only when that succeeds. */
    suspend fun trySetSource(config: SourceConfig): Result<Int> {
        _snapshot.update { it.copy(loading = true) }
        val result = importer.import(config)
        result.onSuccess { c ->
            store.save(config)
            _snapshot.update { CatalogSnapshot(c, true, false, null, it.revision + 1) }
        }.onFailure { _snapshot.update { it.copy(loading = false) } }
        return result.map { c -> c.categories.sumOf { it.channels.size } }
    }

    suspend fun removeSource() {
        store.clear()
        refresh()
    }

    /** Secret-bearing locator for one item. Callers must have passed the authorization check. */
    fun locatorFor(id: ContentId): String? = _snapshot.value.catalog.locatorFor(id)

    companion object {
        fun reasonOf(e: Throwable) = (e as? ImportFailure)?.reason ?: ImportFailureReason.Network
    }
}
