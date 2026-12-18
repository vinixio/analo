package app.analo.domain.preferences

import app.analo.domain.profile.ProfileId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaPreferencesTest {
    private class MemoryStore : MediaPreferencesStore {
        private val map = HashMap<ProfileId, MediaPreferences>()
        override fun load(profile: ProfileId) = map[profile] ?: MediaPreferences()
        override fun save(profile: ProfileId, preferences: MediaPreferences) { map[profile] = preferences }
    }

    @Test fun `language cycle wraps and recovers from unknown values`() {
        assertEquals("en", LanguageOptions.next(null))
        assertEquals("es", LanguageOptions.next("en"))
        assertNull(LanguageOptions.next("es"))
        assertNull(LanguageOptions.next("fr")) // unknown values restart from the first option (default/off)
    }

    @Test fun `contract for stores - profile B does not inherit profile A`() {
        val store: MediaPreferencesStore = MemoryStore()
        val a = ProfileId("a"); val b = ProfileId("b")
        store.save(a, MediaPreferences(audioLanguage = "es", subtitleLanguage = "en"))
        assertEquals(MediaPreferences(), store.load(b))
        assertEquals(MediaPreferences("es", "en"), store.load(a))
    }
}
