package app.analo.providers

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import java.security.MessageDigest

/** Tolerant M3U/M3U8 playlist parser. Every string in the playlist is untrusted input. */
object M3uParser {
    private val attr = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
    private const val UNCATEGORIZED = "Uncategorized"
    private const val MAX_CHANNELS = 100_000

    fun parse(text: String): ImportedCatalog {
        val groups = LinkedHashMap<String, MutableList<Channel>>()
        val locators = HashMap<ContentId, String>()
        val usedIds = HashSet<String>()
        var pending: Extinf? = null
        var count = 0

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> pending = parseExtinf(line)
                line.startsWith("#") || line.isEmpty() -> Unit
                pending != null && isHttp(line) && count < MAX_CHANNELS -> {
                    val info = pending
                    pending = null
                    val id = ContentId(uniqueId(info, usedIds))
                    val name = info.name.ifBlank { id.value }
                    groups.getOrPut(info.group) { mutableListOf() }.add(Channel(id, info.number, name, info.tvgId, info.logo))
                    locators[id] = line
                    count++
                }
                else -> pending = null
            }
        }
        val categories = groups.map { (name, channels) ->
            Category(CategoryId("m3u:" + fingerprint(name)), name, channels)
        }
        return ImportedCatalog(categories, locators)
    }

    private class Extinf(val name: String, val group: String, val tvgId: String?, val number: Int?, val logo: String? = null)

    private fun parseExtinf(line: String): Extinf {
        val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
        val name = line.substringAfterLast(',', missingDelimiterValue = "").trim()
            .ifBlank { attrs["tvg-name"].orEmpty() }
        return Extinf(
            name = name,
            group = attrs["group-title"]?.trim().orEmpty().ifBlank { UNCATEGORIZED },
            tvgId = attrs["tvg-id"]?.trim()?.ifBlank { null },
            logo = attrs["tvg-logo"]?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            number = attrs["tvg-chno"]?.trim()?.toIntOrNull(),
        )
    }

    /**
     * Stable identity: provider tvg-id when present, otherwise a fingerprint of name + group.
     * Never derived from the stream URL, which may rotate (ARCHITECTURE.md section 4).
     * Duplicates get a deterministic ordinal suffix.
     */
    private fun uniqueId(info: Extinf, used: MutableSet<String>): String {
        val base = "m3u:" + fingerprint(info.tvgId ?: "${info.name}|${info.group}")
        var candidate = base
        var n = 2
        while (!used.add(candidate)) candidate = "$base#${n++}"
        return candidate
    }

    private fun fingerprint(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.lowercase().toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }

    private fun isHttp(url: String) = url.startsWith("http://", true) || url.startsWith("https://", true)
}
