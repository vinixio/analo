package app.analo.providers

import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.MediaInfo
import app.analo.domain.catalog.Movie
import app.analo.domain.catalog.MovieCategory
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.IOException
import java.net.URLEncoder

/** Movies from an Xtream-compatible source. Stable ids are `xt:vod:<stream_id>`, never derived from the URL. */
internal class XtreamVod(private val fetcher: HttpFetcher) {
    class Result(val categories: List<MovieCategory>, val locators: Map<ContentId, String>, val error: String? = null)

    /** VOD is optional: any failure yields an empty result so live TV still imports. */
    suspend fun import(config: SourceConfig.XtreamCodes): Result = try {
        load(config)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result(emptyList(), emptyMap(), errorLabel(e))
    }

    private suspend fun load(config: SourceConfig.XtreamCodes): Result {
        val base = config.server.trim().trimEnd('/')
        val auth = "username=${enc(config.username)}&password=${enc(config.password)}"
        val cats = array(fetcher.get("$base/player_api.php?$auth&action=get_vod_categories"))
        val streams = array(fetcher.get("$base/player_api.php?$auth&action=get_vod_streams"))
        val names = cats.mapNotNull { it as? JsonObject }.associate { (it.str("category_id") ?: "") to (it.str("category_name") ?: "") }
        val grouped = LinkedHashMap<String, MutableList<Movie>>()
        val locators = HashMap<ContentId, String>()
        for (element in streams) {
            val o = element as? JsonObject ?: continue
            val sid = o.str("stream_id") ?: continue
            val id = ContentId("xt:vod:$sid")
            val title = o.str("name").orEmpty().ifBlank { id.value }
            val year = o.str("year")?.take(4)?.toIntOrNull() ?: (o["year"] as? JsonPrimitive)?.intOrNull
            val seconds = o.str("duration_secs")?.toLongOrNull()?.takeIf { it > 0 }
            grouped.getOrPut(o.str("category_id").orEmpty()) { mutableListOf() }.add(Movie(id, title, seconds?.times(1000), year, artwork(o.str("stream_icon"))))
            val ext = o.str("container_extension")?.filter { it.isLetterOrDigit() }?.ifBlank { null } ?: "mp4"
            locators[id] = "$base/movie/${pathEnc(config.username)}/${pathEnc(config.password)}/${pathEnc(sid)}.$ext"
        }
        val categories = grouped.map { (cid, movies) ->
            MovieCategory(CategoryId("xt:vod:$cid"), names[cid]?.ifBlank { null } ?: "Uncategorized", movies)
        }
        return Result(categories, locators)
    }

    /** Descriptive metadata of one movie, fetched when its detail page opens. Throws on network failure. */
    suspend fun loadInfo(config: SourceConfig.XtreamCodes, movie: Movie): MediaInfo {
        val base = config.server.trim().trimEnd('/')
        val auth = "username=${enc(config.username)}&password=${enc(config.password)}"
        val raw = movie.id.value.removePrefix("xt:vod:")
        val body = fetcher.get("$base/player_api.php?$auth&action=get_vod_info&vod_id=${enc(raw)}")
        val root = try { Json.parseToJsonElement(body) as? JsonObject } catch (e: kotlinx.serialization.SerializationException) { null }
        return XtreamInfo.parse(root?.get("info") as? JsonObject)
    }

    private fun artwork(raw: String?): String? = raw?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    /** Anything but a list is the server refusing or failing, not an empty catalog. */
    private fun array(body: String): JsonArray = Json.parseToJsonElement(body) as? JsonArray ?: throw IOException("not a list")
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    private fun pathEnc(v: String) = enc(v).replace("+", "%20")
}

/** Safe to log: the kind of failure and the HTTP status, never a message, which may carry the address. */
internal fun errorLabel(e: Exception): String =
    if (e is HttpStatusException) "HTTP ${e.code}" else e.javaClass.simpleName
