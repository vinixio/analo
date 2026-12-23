package app.analo.domain.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileSyncRulesTest {
    private fun p(id: String, role: ProfileRole) = Profile(ProfileId(id), id, role)
    private val admin = p("admin", ProfileRole.Administrator)
    private val kid = p("kid", ProfileRole.Child)
    private val active = ProfileId("kid")

    private fun apply(current: List<Profile>, up: List<Profile> = emptyList(), del: Set<ProfileId> = emptySet(), act: ProfileId = active) =
        ProfileSyncRules.apply(current, act, up, del) { it }

    @Test fun `new and changed profiles are applied`() {
        val out = apply(listOf(admin, kid), up = listOf(p("new", ProfileRole.Standard), kid.copy(name = "Samu")), act = ProfileId("admin"))
        assertEquals(setOf(ProfileId("new"), ProfileId("kid")), out.applied)
        assertEquals("Samu", out.entries.first { it.id == ProfileId("kid") }.name)
        assertEquals(3, out.entries.size)
    }

    @Test fun `the active profile is never promoted`() {
        val out = apply(listOf(admin, kid), up = listOf(kid.copy(role = ProfileRole.Administrator)))
        assertTrue(out.applied.isEmpty())
        assertEquals(ProfileRole.Child, out.entries.first { it.id == active }.role)
    }

    @Test fun `a non active profile may be promoted but the active one never changes role`() {
        val std = p("std", ProfileRole.Standard)
        val promoted = apply(listOf(admin, kid, std), up = listOf(std.copy(role = ProfileRole.Administrator)))
        assertEquals(ProfileRole.Administrator, promoted.entries.first { it.id == ProfileId("std") }.role)
        val demoted = apply(listOf(admin, std), up = listOf(std.copy(role = ProfileRole.Child)), act = ProfileId("std"))
        assertTrue(demoted.applied.isEmpty())
        assertEquals(ProfileRole.Standard, demoted.entries.first { it.id == ProfileId("std") }.role)
    }

    @Test fun `an active restricted profile is not changed at all until it is no longer in use`() {
        val out = apply(listOf(admin, kid), up = listOf(kid.copy(name = "Renamed")))
        assertTrue(out.applied.isEmpty())
        assertEquals("kid", out.entries.first { it.id == active }.name)
        // An active unrestricted profile may still be renamed.
        val renamed = apply(listOf(admin, kid), up = listOf(admin.copy(name = "Mum")), act = ProfileId("admin"))
        assertEquals("Mum", renamed.entries.first { it.id == ProfileId("admin") }.name)
    }

    @Test fun `the last administrator cannot be demoted or deleted`() {
        val demote = apply(listOf(admin, kid), up = listOf(admin.copy(role = ProfileRole.Child)))
        assertTrue(demote.applied.isEmpty())
        assertEquals(ProfileRole.Administrator, demote.entries.first { it.id == ProfileId("admin") }.role)
        val delete = apply(listOf(admin, kid), del = setOf(ProfileId("admin")))
        assertFalse(ProfileId("admin") in delete.applied)
        assertEquals(2, delete.entries.size)
    }

    @Test fun `the active profile is never deleted but unknown ids count as done`() {
        val out = apply(listOf(admin, kid), del = setOf(active, ProfileId("ghost")))
        assertEquals(setOf(ProfileId("ghost")), out.applied)
        assertEquals(2, out.entries.size)
    }

    @Test fun `deleting a regular profile works`() {
        val out = apply(listOf(admin, kid, p("x", ProfileRole.Guest)), del = setOf(ProfileId("x")))
        assertEquals(setOf(ProfileId("x")), out.applied)
        assertEquals(2, out.entries.size)
    }

    @Test fun `the profile limit is enforced`() {
        val full = (1..ProfileRules.MAX_PROFILES).map { p("p$it", if (it == 1) ProfileRole.Administrator else ProfileRole.Standard) }
        val out = apply(full, up = listOf(p("extra", ProfileRole.Standard)), act = ProfileId("p1"))
        assertTrue(out.applied.isEmpty())
        assertEquals(ProfileRules.MAX_PROFILES, out.entries.size)
    }
}
