package app.analo.android.data

import android.content.Context
import app.analo.domain.source.SourceConfig
import org.json.JSONObject

/** Persists the single configured source; credentials only ever hit disk encrypted. */
class SourceStore(context: Context) {
    private val prefs = context.getSharedPreferences("source", Context.MODE_PRIVATE)

    fun load(): SourceConfig? {
        val blob = prefs.getString(KEY, null) ?: return null
        // A lost or invalid key/record is treated as "no source" rather than crashing.
        return runCatching { decode(SecretCipher.decrypt(blob)) }.getOrNull()
    }

    fun save(config: SourceConfig) {
        prefs.edit().putString(KEY, SecretCipher.encrypt(encode(config))).apply()
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private fun encode(c: SourceConfig): String = JSONObject().apply {
        when (c) {
            is SourceConfig.M3uPlaylist -> put("type", "m3u").put("url", c.url.trim())
            is SourceConfig.XtreamCodes ->
                put("type", "xtream").put("server", c.server.trim()).put("user", c.username).put("pass", c.password)
        }
    }.toString()

    private fun decode(s: String): SourceConfig? = JSONObject(s).let {
        when (it.getString("type")) {
            "m3u" -> SourceConfig.M3uPlaylist(it.getString("url"))
            "xtream" -> SourceConfig.XtreamCodes(it.getString("server"), it.getString("user"), it.getString("pass"))
            else -> null
        }
    }

    private companion object { const val KEY = "blob" }
}
