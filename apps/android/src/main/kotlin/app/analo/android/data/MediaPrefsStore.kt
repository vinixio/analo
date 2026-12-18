package app.analo.android.data

import android.content.Context
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.preferences.MediaPreferencesStore
import app.analo.domain.profile.ProfileId

/** Per-profile audio/subtitle language codes. Keys include the profile id, so profiles never share values. */
class MediaPrefsStore(context: Context) : MediaPreferencesStore {
    private val prefs = context.getSharedPreferences("media_prefs", Context.MODE_PRIVATE)

    override fun load(profile: ProfileId) = MediaPreferences(
        audioLanguage = prefs.getString("audio:${profile.value}", null),
        subtitleLanguage = prefs.getString("subs:${profile.value}", null),
    )

    override fun save(profile: ProfileId, preferences: MediaPreferences) {
        prefs.edit()
            .putString("audio:${profile.value}", preferences.audioLanguage)
            .putString("subs:${profile.value}", preferences.subtitleLanguage)
            .apply()
    }
}
