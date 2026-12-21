package app.analo.domain.profile

import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileRulesAvatarTest {
    @Test fun `avatar outside the built-in range falls back to a valid one`() {
        assertEquals(0, ProfileRules.normalizeAvatar(-1))
        assertEquals(0, ProfileRules.normalizeAvatar(ProfileRules.AVATAR_COUNT))
        assertEquals(3, ProfileRules.normalizeAvatar(3))
    }
}
