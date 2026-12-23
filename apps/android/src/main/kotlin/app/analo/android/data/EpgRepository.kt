package app.analo.android.data

import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.EpgGuide
import app.analo.domain.source.SourceConfig
import app.analo.providers.CatalogImporter
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory program guide cache. Per channel entries expire after [TTL_MS]; a failed or empty channel is remembered for
 * [EMPTY_TTL_MS] so the remote cannot trigger a request storm. The cache is dropped whenever the catalog revision
 * changes. Authorization is NOT decided here: callers pass only channels the active profile may see and filter the result.
 */
class EpgRepository(
    private val source: () -> SourceConfig?,
    private val importer: CatalogImporter,
    private val clock: () -> Long,
    /** Local XMLTV copy; consulted before the per-channel short guide. */
    private val store: EpgStore? = null,
) {
    private class Entry(val fetchedAt: Long, val guide: EpgGuide)

    private val cache = ConcurrentHashMap<ContentId, Entry>()
    @Volatile private var revision = -1

    suspend fun load(channels: List<ContentId>, catalogRevision: Int): EpgGuide {
        synchronized(this) {
            if (revision != catalogRevision) { cache.clear(); revision = catalogRevision }
        }
        val now = clock()
        val local = store?.read(channels, now - app.analo.providers.XmltvParser.PAST_MS, now + app.analo.providers.XmltvParser.FUTURE_MS)?.byChannel.orEmpty()
        val stale = channels.distinct().filter { it !in local }.filter { id ->
            val e = cache[id]
            e == null || now - e.fetchedAt > (if (e.guide.byChannel.isEmpty()) EMPTY_TTL_MS else TTL_MS)
        }
        val config = source()
        if (stale.isNotEmpty() && config != null) {
            val fresh = importer.loadEpg(config, stale, now)
            if (revision == catalogRevision) {
                stale.forEach { id -> cache[id] = Entry(now, EpgGuide(fresh.byChannel.filterKeys { it == id })) }
            }
        }
        return EpgGuide(local + channels.filter { it !in local }.mapNotNull { id -> cache[id]?.guide?.byChannel?.get(id)?.let { id to it } }.toMap())
    }

    /** Drops the short-guide cache so a fresh XMLTV import is picked up immediately. */
    fun invalidate() { cache.clear() }

    private companion object {
        const val TTL_MS = 10 * 60_000L
        const val EMPTY_TTL_MS = 2 * 60_000L
    }
}
