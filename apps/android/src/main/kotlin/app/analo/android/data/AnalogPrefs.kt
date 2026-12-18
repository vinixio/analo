package app.analo.android.data

import android.content.Context
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ProfileId
import org.json.JSONObject

/** Per-profile last settled category/channel (non-secret). Only written after playback succeeded. */
class AnalogPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("analog", Context.MODE_PRIVATE)

    data class Saved(val category: CategoryId?, val channel: ContentId?, val byCategory: Map<CategoryId, ContentId>)

    fun load(profile: ProfileId): Saved {
        val json = prefs.getString("p:${profile.value}", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return Saved(null, null, emptyMap())
        val map = json.optJSONObject("by")?.let { o ->
            o.keys().asSequence().associate { CategoryId(it) to ContentId(o.getString(it)) }
        }.orEmpty()
        return Saved(
            json.optString("cat").ifBlank { null }?.let(::CategoryId),
            json.optString("ch").ifBlank { null }?.let(::ContentId),
            map,
        )
    }

    fun save(profile: ProfileId, saved: Saved) {
        val json = JSONObject().put("cat", saved.category?.value.orEmpty()).put("ch", saved.channel?.value.orEmpty())
            .put("by", JSONObject().also { o -> saved.byCategory.forEach { (k, v) -> o.put(k.value, v.value) } })
        prefs.edit().putString("p:${profile.value}", json.toString()).apply()
    }
}
