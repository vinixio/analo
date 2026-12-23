package app.analo.providers

import app.analo.domain.catalog.Channel
import app.analo.domain.source.SourceConfig
import java.io.Reader
import java.net.URLEncoder

/** Opens a URL and hands the body to [block] as a character stream, so large files are never held in memory. */
interface StreamFetcher {
    /** Throws [HttpStatusException] for non-2xx and IOException for network errors. */
    suspend fun <T> open(url: String, block: (Reader) -> T): T
}

/** Downloads and reads an XMLTV guide for the given channels. Never logs or exposes the URL (it may carry credentials). */
class XmltvLoader(private val streams: StreamFetcher) {
    suspend fun load(url: String, channels: List<Channel>, nowMs: Long): XmltvParser.Result {
        val wanted = HashMap<String, MutableList<app.analo.domain.catalog.ContentId>>()
        for (c in channels) c.epgId?.let { wanted.getOrPut(it) { mutableListOf() }.add(c.id) }
        return streams.open(url) { reader -> XmltvParser.parse(reader, wanted, nowMs) }
    }

    companion object {
        /** The URL to use: the user's own when set, otherwise the Xtream standard `xmltv.php`; M3U sources have none. */
        fun effectiveUrl(custom: String?, source: SourceConfig?): String? {
            custom?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            val x = source as? SourceConfig.XtreamCodes ?: return null
            val base = x.server.trim().trimEnd('/')
            return "$base/xmltv.php?username=${URLEncoder.encode(x.username, "UTF-8")}&password=${URLEncoder.encode(x.password, "UTF-8")}"
        }

        fun isValidUrl(url: String): Boolean = runCatching {
            val u = java.net.URI(url.trim())
            (u.scheme == "http" || u.scheme == "https") && !u.host.isNullOrBlank()
        }.getOrDefault(false)
    }
}
