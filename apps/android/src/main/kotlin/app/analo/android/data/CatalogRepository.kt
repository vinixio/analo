package app.analo.android.data

import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.MediaInfo
import app.analo.domain.catalog.SeriesDetail
import java.util.concurrent.ConcurrentHashMap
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
    private val _snapshot = MutableStateFlow(CatalogSnapshot(hasSource = store.load() != null))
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

    // Episodes load on demand. Details and their private locators live only until the next catalog import.
    private val seriesCache = ConcurrentHashMap<ContentId, SeriesDetail>()
    private val episodeLocators = ConcurrentHashMap<ContentId, String>()
    @Volatile private var cacheRevision = -1

    /** Seasons and episodes of one series. Failure is returned, never thrown, so the UI can offer a retry. */
    suspend fun loadSeries(id: ContentId): Result<SeriesDetail> {
        val snap = _snapshot.value
        synchronized(this) {
            if (cacheRevision != snap.revision) {
                seriesCache.clear(); episodeLocators.clear(); cacheRevision = snap.revision
            }
        }
        seriesCache[id]?.let { return Result.success(it) }
        snap.catalog.seriesDetails[id]?.let { return Result.success(it) }
        val series = snap.catalog.series.flatMap { it.series }.firstOrNull { it.id == id }
            ?: return Result.failure(ImportFailure(ImportFailureReason.Empty))
        val config = store.load() ?: return Result.failure(ImportFailure(ImportFailureReason.Empty))
        return importer.loadSeries(config, series).map { result ->
            if (_snapshot.value.revision == snap.revision) {
                seriesCache[id] = result.detail
                result.detail.episodes.forEach { e -> result.locatorFor(e.id)?.let { episodeLocators[e.id] = it } }
            }
            result.detail
        }
    }

    private val movieInfoCache = ConcurrentHashMap<ContentId, MediaInfo>()
    @Volatile private var infoRevision = -1

    /**
     * Descriptive metadata of one movie, fetched when its detail page opens and cached until the next catalog import.
     * Failure yields [MediaInfo.Empty] (not cached, so a later visit retries); the page works without it.
     */
    suspend fun loadMovieInfo(id: ContentId): MediaInfo {
        val snap = _snapshot.value
        synchronized(this) { if (infoRevision != snap.revision) { movieInfoCache.clear(); infoRevision = snap.revision } }
        movieInfoCache[id]?.let { return it }
        val movie = snap.catalog.movies.flatMap { it.movies }.firstOrNull { it.id == id } ?: return MediaInfo.Empty
        val config = store.load() ?: return MediaInfo.Empty
        val info = importer.loadMovieInfo(config, movie)
        if (!info.isEmpty && _snapshot.value.revision == snap.revision) movieInfoCache[id] = info
        return info
    }

    /** Secret-bearing locator for one item. Callers must have passed the authorization check. */
    fun locatorFor(id: ContentId): String? = _snapshot.value.catalog.locatorFor(id) ?: episodeLocators[id]

    companion object {
        fun reasonOf(e: Throwable) = (e as? ImportFailure)?.reason ?: ImportFailureReason.Network
    }
}
