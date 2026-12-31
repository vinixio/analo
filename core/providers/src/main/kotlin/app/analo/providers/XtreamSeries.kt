package app.analo.providers

import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.Season
import app.analo.domain.catalog.Series
import app.analo.domain.catalog.SeriesCategory
import app.analo.domain.catalog.SeriesDetail
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder

/**
 * Series of an Xtream-compatible source. Stable ids are `xt:series:<series_id>` and `xt:episode:<episode_id>`, never
 * derived from a URL. The list is imported with the catalog; seasons and episodes are fetched per series on demand.
 */
internal class XtreamSeries(private val fetcher: HttpFetcher) {
    class ListResult(val categories: List<SeriesCategory>, val error: String? = null)

    /** Series are optional: any failure yields an empty list so live TV and movies still import. */
    suspend fun importList(config: SourceConfig.XtreamCodes): ListResult = try {
        loadList(config)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ListResult(emptyList(), errorLabel(e))
    }

    private suspend fun loadList(config: SourceConfig.XtreamCodes): ListResult {
        val auth = auth(config)
        val base = base(config)
        val cats = list(fetcher.get("$base/player_api.php?$auth&action=get_series_categories"))
        val list = list(fetcher.get("$base/player_api.php?$auth&action=get_series"))
        val names = cats.mapNotNull { it as? JsonObject }.associate { (it.str("category_id") ?: "") to (it.str("category_name") ?: "") }
        val grouped = LinkedHashMap<String, MutableList<Series>>()
        for (element in list) {
            val o = element as? JsonObject ?: continue
            val sid = o.str("series_id") ?: continue
            val id = ContentId("xt:series:$sid")
            val title = o.str("name").orEmpty().ifBlank { id.value }
            val year = (o.str("year") ?: o.str("releaseDate") ?: o.str("release_date"))?.take(4)?.toIntOrNull()
            grouped.getOrPut(o.str("category_id").orEmpty()) { mutableListOf() }.add(Series(id, title, year, artwork(o.str("cover"))))
        }
        return ListResult(
            grouped.map { (cid, series) ->
                SeriesCategory(CategoryId("xt:seriescat:$cid"), names[cid]?.ifBlank { null } ?: "Uncategorized", series)
            },
        )
    }

    /** Fetches the seasons and episodes of one series. Throws on failure; the caller decides how to present it. */
    suspend fun loadDetail(config: SourceConfig.XtreamCodes, series: Series): SeriesDetailResult {
        val rawId = series.id.value.removePrefix("xt:series:")
        val body = fetcher.get("${base(config)}/player_api.php?${auth(config)}&action=get_series_info&series_id=${enc(rawId)}")
        val root = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (e: kotlinx.serialization.SerializationException) {
            throw ImportFailure(ImportFailureReason.Malformed, e)
        } ?: throw ImportFailure(ImportFailureReason.Malformed)
        val episodesNode = root["episodes"]
        val flat = when (episodesNode) {
            is JsonObject -> episodesNode.flatMap { (season, list) -> (list as? JsonArray).orEmpty().map { season.toIntOrNull() to it } }
            is JsonArray -> episodesNode.flatMap { entry ->
                if (entry is JsonArray) entry.map { null to it } else listOf(null to entry)
            }
            else -> emptyList()
        }
        val locators = HashMap<ContentId, String>()
        val episodes = LinkedHashMap<ContentId, Episode>()
        for ((seasonKey, element) in flat) {
            val o = element as? JsonObject ?: continue
            val eid = o.str("id") ?: continue
            val id = ContentId("xt:episode:$eid")
            if (id in episodes) continue
            val season = o.str("season")?.toIntOrNull() ?: seasonKey ?: 1
            val number = o.str("episode_num")?.toIntOrNull() ?: 0
            val title = o.str("title").orEmpty().ifBlank { id.value }
            val info = o["info"] as? JsonObject
            val seconds = info?.str("duration_secs")?.toLongOrNull()?.takeIf { it > 0 }
            val plot = info?.str("plot")?.trim()?.ifBlank { null }
            episodes[id] = Episode(id, series.id, season, number, title, seconds?.times(1000), artwork(info?.str("movie_image")), plot)
            val ext = o.str("container_extension")?.filter { it.isLetterOrDigit() }?.ifBlank { null } ?: "mp4"
            locators[id] = "${base(config)}/series/${pathEnc(config.username)}/${pathEnc(config.password)}/${pathEnc(eid)}.$ext"
        }
        val seasons = episodes.values
            .groupBy { it.seasonNumber }
            .toSortedMap()
            .map { (n, list) -> Season(n, list.sortedWith(compareBy({ it.number }, { it.title }))) }
        return SeriesDetailResult(SeriesDetail(series, seasons, XtreamInfo.parse(root["info"] as? JsonObject)), locators)
    }

    private fun base(c: SourceConfig.XtreamCodes) = c.server.trim().trimEnd('/')
    private fun auth(c: SourceConfig.XtreamCodes) = "username=${enc(c.username)}&password=${enc(c.password)}"
    private fun artwork(raw: String?): String? = raw?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    /** Anything but a list is the server refusing or failing, not an empty catalog. */
    private fun list(body: String): JsonArray = Json.parseToJsonElement(body) as? JsonArray ?: throw java.io.IOException("not a list")

    private fun array(body: String): JsonArray = Json.parseToJsonElement(body) as? JsonArray ?: JsonArray(emptyList())
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    private fun pathEnc(v: String) = enc(v).replace("+", "%20")
}

/** Episodes of one series plus their secret-bearing locators, kept apart. [toString] is redacted. */
class SeriesDetailResult(val detail: SeriesDetail, private val locators: Map<ContentId, String>) {
    fun locatorFor(id: ContentId): String? = locators[id]
    val locatorIds: Set<ContentId> get() = locators.keys
    override fun toString() = "SeriesDetailResult(seasons=${detail.seasons.size}, locators=${locators.size})"
}
