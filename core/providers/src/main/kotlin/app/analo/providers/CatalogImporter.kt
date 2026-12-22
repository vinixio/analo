package app.analo.providers

import app.analo.domain.source.SourceConfig
import app.analo.domain.source.SourceValidator
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** Single entry point turning a [SourceConfig] into a catalog. Never logs URLs or credentials. */
class CatalogImporter(private val fetcher: HttpFetcher) {

    suspend fun import(config: SourceConfig): Result<ImportedCatalog> = try {
        if (SourceValidator.validate(config).isNotEmpty()) throw ImportFailure(ImportFailureReason.InvalidConfig)
        val catalog = when (config) {
            is SourceConfig.M3uPlaylist -> M3uParser.parse(fetcher.get(config.url.trim()))
            is SourceConfig.XtreamCodes -> XtreamClient(fetcher).importLive(config)
        }
        if (catalog.categories.isEmpty()) throw ImportFailure(ImportFailureReason.Empty)
        Result.success(catalog)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ImportFailure) {
        Result.failure(e)
    } catch (e: HttpStatusException) {
        val reason = if (e.code == 401 || e.code == 403) ImportFailureReason.Unauthorized else ImportFailureReason.Network
        Result.failure(ImportFailure(reason))
    } catch (e: IOException) {
        Result.failure(ImportFailure(ImportFailureReason.Network))
    }

    /**
     * Program guide for the given live channels. Optional by design: M3U sources and failures
     * yield an empty guide, so live TV never depends on it. [nowMs] bounds retention.
     */
    suspend fun loadEpg(config: SourceConfig, channels: List<app.analo.domain.catalog.ContentId>, nowMs: Long): app.analo.domain.epg.EpgGuide {
        val xtream = config as? SourceConfig.XtreamCodes ?: return app.analo.domain.epg.EpgGuide.Empty
        return XtreamEpg(fetcher).load(xtream, channels, nowMs)
    }

    /** Descriptive metadata of one movie. Optional by design: any failure yields [MediaInfo.Empty]. */
    suspend fun loadMovieInfo(config: SourceConfig, movie: app.analo.domain.catalog.Movie): app.analo.domain.catalog.MediaInfo = try {
        val xtream = config as? SourceConfig.XtreamCodes
        if (xtream == null) app.analo.domain.catalog.MediaInfo.Empty else XtreamClient(fetcher).loadMovieInfo(xtream, movie)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        app.analo.domain.catalog.MediaInfo.Empty
    }

    /** Loads seasons and episodes of one series on demand. Only Xtream sources have series. */
    suspend fun loadSeries(config: SourceConfig, series: app.analo.domain.catalog.Series): Result<SeriesDetailResult> = try {
        val xtream = config as? SourceConfig.XtreamCodes ?: throw ImportFailure(ImportFailureReason.Empty)
        Result.success(XtreamClient(fetcher).loadSeriesDetail(xtream, series))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ImportFailure) {
        Result.failure(e)
    } catch (e: HttpStatusException) {
        val reason = if (e.code == 401 || e.code == 403) ImportFailureReason.Unauthorized else ImportFailureReason.Network
        Result.failure(ImportFailure(reason))
    } catch (e: IOException) {
        Result.failure(ImportFailure(ImportFailureReason.Network))
    }
}
