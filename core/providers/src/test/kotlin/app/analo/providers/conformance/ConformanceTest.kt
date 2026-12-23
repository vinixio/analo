package app.analo.providers.conformance

import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ProgressRules
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy
import app.analo.providers.M3uParser
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Runs the shared fixtures against the Android implementation. Roku runs the same files against BrightScript. */
class ConformanceTest {
    @Test fun `authorization fixtures`() {
        val fixture = Fixtures.load("authorization.json")
        val catalog = fixture.getValue("catalog").arr().map { c ->
            val o = c.obj()
            Category(CategoryId(o.str("id")), o.str("name"), o.getValue("channels").arr().map { ch ->
                Channel(ContentId(ch.obj().str("id")), null, ch.obj().str("name"))
            })
        }
        for (case in fixture.getValue("cases").arr().map { it.obj() }) {
            val profile = Profile(ProfileId("p"), "p", ProfileRole.valueOf(case.str("role")))
            val policy = ParentalPolicy(
                allowed = case.strings("allowed").map(::ContentId).toSet(),
                denied = case.strings("denied").map(::ContentId).toSet(),
            )
            val actual = Authorization.filter(profile, policy, catalog).associate { c -> c.id.value to c.channels.map { it.id.value } }
            val expected = case.getValue("visible").obj().mapValues { (_, v) -> v.arr().map { (it as kotlinx.serialization.json.JsonPrimitive).content } }
            assertEquals(expected, actual, case.str("name"))
            for (id in case.strings("notVisible")) {
                assertFalse(Authorization.canAccess(profile, policy, ContentId(id)), "${case.str("name")}: $id")
            }
        }
    }

    @Test fun `progress constants match the fixture`() {
        val c = Fixtures.load("progress.json").getValue("constants").obj()
        assertEquals(c.long("checkpointIntervalMs"), ProgressRules.CHECKPOINT_INTERVAL_MS)
        assertEquals(c.long("minVisibleMs"), ProgressRules.MIN_VISIBLE_MS)
        assertEquals(0.95, ProgressRules.COMPLETE_FRACTION)
    }

    @Test fun `isComplete fixtures`() {
        for (case in Fixtures.load("progress.json").getValue("isComplete").arr().map { it.obj() }) {
            assertEquals(
                case.bool("expect"),
                ProgressRules.isComplete(case.long("positionMs"), case.longOrNull("durationMs"), case.bool("ended")),
                case.str("name"),
            )
        }
    }

    @Test fun `continue watching fixtures`() {
        for (case in Fixtures.load("progress.json").getValue("continueWatching").arr().map { it.obj() }) {
            assertEquals(case.bool("expect"), ProgressRules.shouldShowInContinueWatching(progress(case.getValue("progress").obj())), case.str("name"))
        }
    }

    @Test fun `resume fixtures`() {
        for (case in Fixtures.load("progress.json").getValue("resume").arr().map { it.obj() }) {
            val p = case["progress"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.obj()?.let(::progress)
            val expected = case.getValue("expect").obj()
            val actual = ResumePolicy.decide(p, case.longOrNull("durationMs"))
            when (expected.str("type")) {
                "FromStart" -> assertEquals(ResumeDecision.FromStart, actual, case.str("name"))
                "Resume" -> assertEquals(ResumeDecision.Resume(expected.long("positionMs")), actual, case.str("name"))
                else -> error("unknown expectation")
            }
        }
    }

    @Test fun `m3u fixture parses with stable ids`() {
        val fixture = Fixtures.load("m3u.json")
        val text = fixture.strings("playlist").joinToString("\n")
        val catalog = M3uParser.parse(text)
        val actual = catalog.categories.map { c ->
            c.name to c.channels.map { listOf(it.id.value, it.number?.toString(), it.name, it.epgId, it.logo) }
        }
        val expected = fixture.getValue("expect").obj().getValue("categories").arr().map { c ->
            val o = c.obj()
            o.str("name") to o.getValue("channels").arr().map { ch ->
                val a = ch.arr()
                a.map { (it as kotlinx.serialization.json.JsonPrimitive).takeIf { p -> p.contentOrNull != null }?.content }
            }
        }
        assertEquals(expected, actual)

        val replace = fixture.getValue("rotatedPlaylistKeepsIds").obj().getValue("replace").obj()
        val rotated = M3uParser.parse(text.replace(replace.str("from"), replace.str("to")))
        assertEquals(catalog.categories.flatMap { c -> c.channels.map { it.id } }, rotated.categories.flatMap { c -> c.channels.map { it.id } })
        assertTrue(catalog.categories.isNotEmpty())
    }

    private fun progress(o: JsonObject) = PlaybackProgress(
        key = ProgressKey(ProfileId("p"), ContentId("c")),
        positionMs = o.long("positionMs"),
        maxPositionMs = o.long("maxPositionMs"),
        durationMs = o.longOrNull("durationMs"),
        status = ProgressStatus.valueOf(o.str("status")),
        lastPlayedAt = 0L,
        hidden = o.bool("hidden"),
    )
}
