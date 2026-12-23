package app.analo.providers.conformance

import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.ProfileRules
import app.analo.domain.security.AdminSecurity
import app.analo.domain.security.AttemptLimiter
import app.analo.domain.security.LimiterState
import app.analo.domain.security.PinPolicy
import app.analo.domain.security.PinResult
import app.analo.domain.security.PinVerifier
import app.analo.domain.security.SecurityStorage
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Attempt limiter, favorites and profile rules fixtures. Roku runs the same files against BrightScript. */
class DomainConformanceTest {
    private class MemoryStorage : SecurityStorage {
        var verifier: PinVerifier? = null
        var limiter = LimiterState()
        override fun loadVerifier() = verifier
        override fun saveVerifier(verifier: PinVerifier) { this.verifier = verifier }
        override fun loadLimiter() = limiter
        override fun saveLimiter(state: LimiterState) { limiter = state }
    }

    @Test fun `attempt limiter fixtures`() {
        val fixture = Fixtures.load("attempt-limiter.json")
        val constants = fixture.getValue("constants").obj()
        assertEquals(constants.int("freeAttempts"), AttemptLimiter.FREE_ATTEMPTS)
        val pin = fixture.str("pin")
        assertTrue(PinPolicy.isValidFormat(pin) && PinPolicy.isValidFormat(fixture.str("wrongPin")))
        for (case in fixture.getValue("cases").arr().map { it.obj() }) {
            val storage = MemoryStorage()
            var now = 0L
            // A low iteration count keeps the test fast; the limiter does not depend on it.
            val security = AdminSecurity(storage, { now }, iterations = 1_000)
            assertTrue(security.setPin(pin))
            storage.limiter = LimiterState()
            for (step in case.getValue("steps").arr().map { it.obj() }) {
                now = step.long("atMs")
                val expect = step.getValue("expect").obj()
                val name = "${case.str("name")} @${now}"
                val result = security.verify(step.str("pin"))
                when (expect.str("result")) {
                    "Success" -> assertEquals(PinResult.Success, result, name)
                    "Wrong" -> assertEquals(PinResult.Wrong(expect.int("attemptsBeforeLock")), result, name)
                    "Locked" -> assertEquals(PinResult.Locked(expect.long("remainingMs")), result, name)
                    else -> error("unknown result")
                }
                assertEquals(LimiterState(expect.int("failures"), expect.long("lockedUntilMs")), storage.limiter, name)
            }
        }
    }

    @Test fun `favorites toggle fixtures`() {
        val fixture = Fixtures.load("favorites.json")
        assertEquals(fixture.getValue("constants").obj().int("maxFavorites"), Favorites.MAX_FAVORITES)
        for (case in fixture.getValue("toggle").arr().map { it.obj() }) {
            var favorites = Favorites(case.strings("start").map(::ContentId))
            case.strings("toggle").forEach { favorites = favorites.toggle(ContentId(it)) }
            assertEquals(case.strings("expect"), favorites.ids.map { it.value }, case.str("name"))
        }
    }

    @Test fun `favorites cap fixtures`() {
        for (case in Fixtures.load("favorites.json").getValue("cap").arr().map { it.obj() }) {
            val prefix = case.str("startPrefix")
            var favorites = Favorites((case.int("startCount") downTo 1).map { ContentId("$prefix$it") })
            case.strings("toggle").forEach { favorites = favorites.toggle(ContentId(it)) }
            val ids = favorites.ids.map { it.value }
            val name = case.str("name")
            assertEquals(case.int("expectCount"), ids.size, name)
            assertEquals(case.str("expectFirst"), ids.first(), name)
            assertEquals(case.str("expectLast"), ids.last(), name)
            assertEquals(case.bool("expectContainsOldest"), "${prefix}1" in ids, name)
            assertEquals(ids.size, ids.toSet().size, name)
        }
    }

    @Test fun `favorites select fixtures`() {
        for (case in Fixtures.load("favorites.json").getValue("select").arr().map { it.obj() }) {
            val profile = Profile(ProfileId("p"), "p", ProfileRole.valueOf(case.str("role")))
            val policy = ParentalPolicy(case.strings("allowed").map(::ContentId).toSet(), case.strings("denied").map(::ContentId).toSet())
            val actual = Favorites(case.strings("favorites").map(::ContentId))
                .select(profile, policy, case.strings("candidates")) { ContentId(it) }
            assertEquals(case.strings("expect"), actual, case.str("name"))
        }
    }

    @Test fun `profile rules fixtures`() {
        val fixture = Fixtures.load("profile-rules.json")
        val c = fixture.getValue("constants").obj()
        assertEquals(c.int("maxProfiles"), ProfileRules.MAX_PROFILES)
        assertEquals(c.int("maxNameLength"), ProfileRules.MAX_NAME_LENGTH)
        assertEquals(c.int("avatarCount"), ProfileRules.AVATAR_COUNT)
        for (case in fixture.getValue("normalizeName").arr().map { it.obj() }) {
            assertEquals(case.str("expect"), ProfileRules.normalizeName(case.str("raw")), case.str("name"))
        }
        for (case in fixture.getValue("normalizeAvatar").arr().map { it.obj() }) {
            assertEquals(case.int("expect"), ProfileRules.normalizeAvatar(case.int("raw")), "avatar ${case.int("raw")}")
        }
        for (case in fixture.getValue("canCreate").arr().map { it.obj() }) {
            assertEquals(case.bool("expect"), ProfileRules.canCreate(profiles(case), case.str("newName")), case.str("name"))
        }
        for (case in fixture.getValue("canDelete").arr().map { it.obj() }) {
            val existing = profiles(case)
            val target = existing.firstOrNull { it.name == case.str("target") } ?: Profile(ProfileId(case.str("target")), case.str("target"), ProfileRole.Standard)
            assertEquals(case.bool("expect"), ProfileRules.canDelete(existing, target), case.str("name"))
        }
    }

    private fun profiles(case: JsonObject): List<Profile> = case.getValue("existing").arr().map {
        val pair = it.arr()
        val name = (pair[0] as kotlinx.serialization.json.JsonPrimitive).content
        Profile(ProfileId(name), name, ProfileRole.valueOf((pair[1] as kotlinx.serialization.json.JsonPrimitive).content))
    }
}
