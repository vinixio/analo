package app.analo.android.data

import android.content.Context
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ProfileId
import org.json.JSONArray

/**
 * Per profile, the most recent series the profile has played (ids only, never URLs). Episode progress is keyed by
 * episode id alone, so this is how Continue Watching knows which series' episodes to load.
 */
class SeriesPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("series_prefs", Context.MODE_PRIVATE)

    fun recent(profile: ProfileId): List<ContentId> {
        val raw = prefs.getString("played:${profile.value}", null) ?: return emptyList()
        return runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { ContentId(a.getString(it)) } } }.getOrDefault(emptyList())
    }

    @Synchronized
    fun remember(profile: ProfileId, series: ContentId) {
        val updated = (listOf(series) + recent(profile).filter { it != series }).take(MAX_REMEMBERED)
        prefs.edit().putString("played:${profile.value}", JSONArray(updated.map { it.value }).toString()).apply()
    }

    /** Replaces the remembered list with one received from the account. */
    @Synchronized
    fun replace(profile: ProfileId, series: List<ContentId>) {
        prefs.edit().putString("played:${profile.value}", JSONArray(series.take(MAX_REMEMBERED).map { it.value }).toString()).commit()
    }

    companion object { const val MAX_REMEMBERED = 20 }
}
