package app.analo.domain.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileRulesTest {
    private val admin = Profile(ProfileId("a"), "Admin", ProfileRole.Administrator)
    private val kid = Profile(ProfileId("k"), "Kid", ProfileRole.Child)

    @Test fun `names are normalized and must be unique and non empty`() {
        assertEquals("Ana Maria", ProfileRules.normalizeName("  Ana   Maria "))
        assertFalse(ProfileRules.canCreate(listOf(admin), "  "))
        assertFalse(ProfileRules.canCreate(listOf(admin), "admin"))
        assertTrue(ProfileRules.canCreate(listOf(admin), "Grandma"))
    }

    @Test fun `profile count is capped`() {
        val many = (1..ProfileRules.MAX_PROFILES).map { Profile(ProfileId("$it"), "P$it", ProfileRole.Standard) }
        assertFalse(ProfileRules.canCreate(many, "Another"))
    }

    @Test fun `last administrator cannot be deleted`() {
        assertFalse(ProfileRules.canDelete(listOf(admin, kid), admin))
        assertTrue(ProfileRules.canDelete(listOf(admin, kid), kid))
        val second = Profile(ProfileId("b"), "Second", ProfileRole.Administrator)
        assertTrue(ProfileRules.canDelete(listOf(admin, second), admin))
    }
}
