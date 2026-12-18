package app.analo.domain.preferences

import app.analo.domain.profile.ProfileId

/**
 * Audio and subtitle preferences of one profile (PRD F07). Languages are stored as codes, never as ephemeral
 * track indexes, and resolved against the real track metadata each time. A null audio language means "device
 * default"; a null subtitle language means subtitles off.
 */
data class MediaPreferences(
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
)

/** Persistence port. Implementations key strictly by profile so preferences never leak between profiles. */
interface MediaPreferencesStore {
    fun load(profile: ProfileId): MediaPreferences
    fun save(profile: ProfileId, preferences: MediaPreferences)
}

object LanguageOptions {
    /** Offered languages for the first release; null is the default (audio) or off (subtitles). */
    val supported: List<String?> = listOf(null, "en", "es")

    /** Next option in the cycle, wrapping around. Unknown current values restart from the first option. */
    fun next(current: String?): String? {
        val i = supported.indexOf(current)
        return supported[(i + 1) % supported.size]
    }
}
