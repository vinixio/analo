package app.analo.providers

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.source.SourceConfig
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder

/** Compatible Xtream Codes API adapter: live channels, movies and series. */
class XtreamClient(private val fetcher: HttpFetcher) {

    suspend fun importLive(config: SourceConfig.XtreamCodes): ImportedCatalog {
        val base = config.server.trim().trimEnd('/')
        val auth = "username=${enc(config.username)}&password=${enc(config.password)}"
        val categoriesJson = fetchArray("$base/player_api.php?$auth&action=get_live_categories")
        val streamsJson = fetchArray("$base/player_api.php?$auth&action=get_live_streams")

        val names = categoriesJson.mapNotNull { it as? JsonObject }.associate {
            (it.str("category_id") ?: "") to (it.str("category_name") ?: "")
        }
        val grouped = LinkedHashMap<String, MutableList<Channel>>()
        val locators = HashMap<ContentId, String>()
        for (element in streamsJson) {
            val obj = element as? JsonObject ?: continue
            val streamId = obj.str("stream_id") ?: continue
            val id = ContentId("xt:live:$streamId")
            val name = obj.str("name").orEmpty().ifBlank { id.value }
            val category = obj.str("category_id").orEmpty()
            val number = (obj["num"] as? JsonPrimitive)?.intOrNull
            grouped.getOrPut(category) { mutableListOf() }.add(Channel(id, number, name, obj.str("epg_channel_id")?.trim()?.ifBlank { null }, obj.str("stream_icon")?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }))
            locators[id] = "$base/live/${pathEnc(config.username)}/${pathEnc(config.password)}/${pathEnc(streamId)}.m3u8"
        }
        val categories = grouped.map { (cid, channels) ->
            Category(CategoryId("xt:$cid"), names[cid]?.ifBlank { null } ?: "Uncategorized", channels)
        }
        val vod = XtreamVod(fetcher).import(config)
        val series = XtreamSeries(fetcher).importList(config)
        return ImportedCatalog(
            categories, locators + vod.locators, vod.categories, series.categories,
            moviesError = vod.error, seriesError = series.error,
        )
    }

    /** Seasons and episodes of one series, fetched when the user opens it. */
    suspend fun loadSeriesDetail(config: SourceConfig.XtreamCodes, series: app.analo.domain.catalog.Series): SeriesDetailResult =
        XtreamSeries(fetcher).loadDetail(config, series)

    /** Descriptive metadata of one movie, fetched when its detail page opens. */
    suspend fun loadMovieInfo(config: SourceConfig.XtreamCodes, movie: app.analo.domain.catalog.Movie): app.analo.domain.catalog.MediaInfo =
        XtreamVod(fetcher).loadInfo(config, movie)

    private suspend fun fetchArray(url: String): JsonArray {
        val body = fetcher.get(url)
        val element: JsonElement = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            throw ImportFailure(ImportFailureReason.Malformed, e)
        }
        // Xtream servers answer rejected credentials with an object or an empty body, not an array.
        return element as? JsonArray ?: throw ImportFailure(ImportFailureReason.Unauthorized)
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    private fun pathEnc(v: String) = enc(v).replace("+", "%20")
}
