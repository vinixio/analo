package app.analo.android.data

import android.util.Log
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.MediaInfo
import app.analo.domain.catalog.SeriesDetail
import java.util.concurrent.ConcurrentHashMap
import app.analo.domain.source.SourceConfig
import app.analo.providers.CatalogImporter
import app.analo.providers.HttpFetcher
import app.analo.providers.ImportFailure
import app.analo.providers.ImportFailureReason
import app.analo.providers.ImportedCatalog
import app.analo.providers.RecordedResponses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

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
    private val fetcher: HttpFetcher,
    /** Patient variant for whole-catalog downloads. */
    private val catalogFetcher: HttpFetcher,
    private val cache: CatalogCache,
    private val fallback: () -> ImportedCatalog,
) {
    /** For the on-demand requests (series, movie details); catalog imports record their responses. */
    private val importer = CatalogImporter(fetcher)
    private val _snapshot = MutableStateFlow(CatalogSnapshot(hasSource = store.load() != null))
    val snapshot: StateFlow<CatalogSnapshot> = _snapshot

    val savedSource: SourceConfig? get() = store.load()

    /**
     * Loads the saved source, or the build's fallback catalog (debug fixtures; empty in release). The copy kept from the
     * last good import is shown first, and the network import then replaces it in the background.
     */
    suspend fun refresh() {
        val config = store.load()
        if (config == null) {
            cache.clear()
            _snapshot.update { CatalogSnapshot(fallback(), hasSource = false, loading = false, revision = it.revision + 1) }
            return
        }
        _snapshot.update { it.copy(loading = true, hasSource = true, error = null) }
        val kept = withContext(Dispatchers.Default) {
            cache.load(config)?.let { CatalogImporter(it.replaying()).import(config).getOrNull() }
        }
        if (kept != null) _snapshot.update { CatalogSnapshot(kept, true, false, null, it.revision + 1) }

        // A source that is slow or failing is asked again until everything has arrived.
        var shown = kept
        var attempt = 0
        while (true) {
            val responses = RecordedResponses()
            val result = withContext(Dispatchers.Default) { CatalogImporter(responses.recording(catalogFetcher)).import(config) }
            // The source may have been replaced or removed while this was downloading.
            if (store.load() != config) return
            var done = false
            result
                .onSuccess { imported ->
                    // A section the source failed to deliver keeps what was there, on screen and in the kept copy.
                    val c = imported.keepingFrom(shown)
                    logCatalog(c)
                    // Publishing an identical catalog would only disturb whatever the viewer is doing.
                    val previous = shown
                    if (previous == null || !c.sameContentAs(previous)) {
                        _snapshot.update { CatalogSnapshot(c, true, false, null, it.revision + 1) }
                    } else {
                        _snapshot.update { it.copy(loading = false, error = null) }
                    }
                    if (!imported.loses(previous)) withContext(Dispatchers.IO) { cache.save(config, responses) }
                    shown = c
                    done = imported.moviesError == null && imported.seriesError == null
                }
                .onFailure { e ->
                    val reason = reasonOf(e)
                    Log.i("AnaloCatalog", "import failed ($reason)")
                    _snapshot.update { it.copy(loading = false, error = reason) }
                    // Rejected credentials do not fix themselves.
                    done = reason == ImportFailureReason.Unauthorized
                }
            if (done) return
            delay(RETRY_MS[attempt.coerceAtMost(RETRY_MS.lastIndex)])
            attempt++
            if (store.load() != config) return
        }
    }

    /** Counts and error kinds only: no names, addresses or credentials. */
    private fun logCatalog(c: ImportedCatalog) {
        Log.i(
            "AnaloCatalog",
            "channels ${c.categories.sumOf { it.channels.size }}, movies ${c.movies.sumOf { it.movies.size }}" +
                " (${c.moviesError ?: "ok"}), series ${c.series.sumOf { it.series.size }} (${c.seriesError ?: "ok"})",
        )
    }

    /** Validates by importing first, and replaces the saved source only when that succeeds. */
    suspend fun trySetSource(config: SourceConfig): Result<Int> {
        _snapshot.update { it.copy(loading = true) }
        val responses = RecordedResponses()
        val result = withContext(Dispatchers.Default) { CatalogImporter(responses.recording(catalogFetcher)).import(config) }
        result.onSuccess { c ->
            store.save(config)
            withContext(Dispatchers.IO) { cache.save(config, responses) }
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
        /** Waits between attempts while part of the catalog is missing; the last one repeats. */
        private val RETRY_MS = longArrayOf(60_000, 120_000, 300_000, 600_000)

        fun reasonOf(e: Throwable) = (e as? ImportFailure)?.reason ?: ImportFailureReason.Network
    }
}
