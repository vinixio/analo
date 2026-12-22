package app.analo.android.data

import android.content.Context
import app.analo.domain.source.SourceConfig
import app.analo.providers.XmltvLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/** What the settings screen shows about the guide. Contains no URL. */
data class EpgStatus(
    val updating: Boolean = false,
    val updatedAtMs: Long? = null,
    val programs: Int = 0,
    val failed: Boolean = false,
    /** True when a guide URL exists (custom or derived from the source). */
    val configured: Boolean = false,
)

/** The user's optional XMLTV URL. It usually carries credentials, so it is stored encrypted like the source. */
class EpgUrlStore(context: Context) {
    private val prefs = context.getSharedPreferences("epg_url", Context.MODE_PRIVATE)
    fun load(): String? = prefs.getString("blob", null)?.let { runCatching { SecretCipher.decrypt(it) }.getOrNull() }?.ifBlank { null }
    fun save(url: String?) {
        if (url.isNullOrBlank()) prefs.edit().remove("blob").apply() else prefs.edit().putString("blob", SecretCipher.encrypt(url.trim())).apply()
    }
}

/**
 * Keeps the local guide fresh: downloads the XMLTV file in the background, streams it into [EpgStore], and refreshes
 * it at most every [REFRESH_MS] unless forced. Failures keep the previous guide and never affect live TV.
 */
class EpgSync(
    private val urls: EpgUrlStore,
    private val catalog: CatalogRepository,
    private val store: EpgStore,
    private val loader: XmltvLoader,
    private val clock: () -> Long,
    private val onUpdated: () -> Unit,
) {
    private val lock = Mutex()
    private val _status = MutableStateFlow(EpgStatus())
    val status: StateFlow<EpgStatus> = _status

    val customUrl: String? get() = urls.load()

    private fun effective() = XmltvLoader.effectiveUrl(urls.load(), catalog.savedSource)

    fun refreshStatus() {
        _status.update { it.copy(updatedAtMs = store.updatedAt(), programs = store.programCount(), configured = effective() != null) }
    }

    /** Saves the custom URL (blank clears it, returning to the derived one) and forces a fresh download. */
    fun setCustomUrl(url: String?) {
        urls.save(url)
        if (effective() == null) store.clear()
        refreshStatus()
    }

    suspend fun refresh(force: Boolean) {
        val url = effective()
        if (url == null) { refreshStatus(); return }
        if (!lock.tryLock()) return
        try {
            val last = store.updatedAt()
            if (!force && last != null && clock() - last < REFRESH_MS) { refreshStatus(); return }
            val channels = catalog.snapshot.value.catalog.categories.flatMap { it.channels }
            if (channels.none { it.epgId != null }) { refreshStatus(); return }
            _status.update { it.copy(updating = true, failed = false, configured = true) }
            try {
                val now = clock()
                val result = loader.load(url, channels, now)
                // An empty result is treated as a failure so a bad URL never wipes a good guide.
                if (result.guide.byChannel.isEmpty()) throw java.io.IOException("empty guide")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.replaceAll(result.guide, now) }
                onUpdated()
                _status.update { it.copy(updating = false, failed = false) }
            } catch (e: CancellationException) {
                _status.update { it.copy(updating = false) }
                throw e
            } catch (e: Exception) {
                _status.update { it.copy(updating = false, failed = true) }
            }
            refreshStatus()
        } finally {
            lock.unlock()
        }
    }

    private companion object { const val REFRESH_MS = 6L * 60 * 60 * 1000 }
}
