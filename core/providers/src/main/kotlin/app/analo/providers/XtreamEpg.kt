package app.analo.providers

import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.EpgGuide
import app.analo.domain.epg.EpgRules
import app.analo.domain.epg.Program
import app.analo.domain.source.SourceConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder
import java.util.Base64

/**
 * Short EPG of an Xtream-compatible source (`get_short_epg`). Titles and descriptions are base64-encoded and times are
 * epoch seconds, usually as strings. The guide is optional: any failure of a channel yields no data for that channel,
 * never an exception, so live TV is unaffected. URLs and credentials are never logged or put in exceptions here.
 */
internal class XtreamEpg(private val fetcher: HttpFetcher) {

    suspend fun load(config: SourceConfig.XtreamCodes, channels: List<ContentId>, nowMs: Long): EpgGuide {
        val ids = channels.filter { it.value.startsWith(PREFIX) }.distinct().take(MAX_CHANNELS)
        if (ids.isEmpty()) return EpgGuide.Empty
        val gate = Semaphore(CONCURRENCY)
        val loaded = coroutineScope {
            ids.map { id -> async { gate.withPermit { id to loadOne(config, id, nowMs) } } }.awaitAll()
        }
        return EpgGuide(loaded.filter { it.second.isNotEmpty() }.toMap())
    }

    private suspend fun loadOne(config: SourceConfig.XtreamCodes, id: ContentId, nowMs: Long): List<Program> = try {
        val base = config.server.trim().trimEnd('/')
        val auth = "username=${enc(config.username)}&password=${enc(config.password)}"
        val raw = id.value.removePrefix(PREFIX)
        val body = fetcher.get("$base/player_api.php?$auth&action=get_short_epg&stream_id=${enc(raw)}&limit=$LIMIT")
        parse(body, id, nowMs)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    companion object {
        private const val PREFIX = "xt:live:"
        const val MAX_CHANNELS = 60
        private const val CONCURRENCY = 4
        private const val LIMIT = 12

        /** Parses one `get_short_epg` body. Malformed bodies and entries are ignored. */
        fun parse(body: String, channel: ContentId, nowMs: Long): List<Program> {
            val root = try {
                Json.parseToJsonElement(body) as? JsonObject
            } catch (e: Exception) {
                null
            } ?: return emptyList()
            val listings = root["epg_listings"] as? JsonArray ?: return emptyList()
            val programs = listings.mapNotNull { element ->
                val o = element as? JsonObject ?: return@mapNotNull null
                val start = o.str("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
                val end = o.str("stop_timestamp")?.toLongOrNull() ?: return@mapNotNull null
                val title = decode(o.str("title")).orEmpty()
                Program(channel, title.trim(), start * 1000, end * 1000, decode(o.str("description"))?.trim()?.ifBlank { null })
            }
            return EpgRules.normalize(programs, nowMs)
        }

        /** Base64 (UTF-8) as sent by Xtream; falls back to the raw text when a server sends it unencoded. */
        private fun decode(value: String?): String? {
            if (value == null) return null
            return try {
                String(Base64.getDecoder().decode(value.trim()), Charsets.UTF_8)
            } catch (e: IllegalArgumentException) {
                value
            }
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    }
}
