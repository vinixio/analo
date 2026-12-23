package app.analo.android.data

import android.content.Context
import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import app.analo.domain.favorites.FavoritesStore
import app.analo.domain.profile.ProfileId
import org.json.JSONArray

/** Per-profile favorites as ids only (never URLs or secrets). Keys include the profile id; writes are committed synchronously. */
class FavoritesPrefs(context: Context) : FavoritesStore {
    private val prefs = context.getSharedPreferences("favorites_prefs", Context.MODE_PRIVATE)

    override fun load(profile: ProfileId): Favorites {
        val raw = prefs.getString(key(profile), null) ?: return Favorites()
        return runCatching {
            val a = JSONArray(raw)
            Favorites((0 until a.length()).map { ContentId(a.getString(it)) }.distinct())
        }.getOrDefault(Favorites())
    }

    @Synchronized
    override fun save(profile: ProfileId, favorites: Favorites) {
        prefs.edit().putString(key(profile), JSONArray(favorites.ids.map { it.value }).toString()).commit()
    }

    private fun key(profile: ProfileId) = "fav:${profile.value}"
}
