package app.analo.domain.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SyncPlannerTest {
    private val k = SyncKey(SyncKind.Favorites, "p1")
    private val other = SyncKey(SyncKind.Media, "p1")
    private fun fp(s: String) = SyncPlanner.fingerprint(s)
    private fun rec(key: SyncKey = k, value: String?, at: Long = 100, device: String = "B") =
        SyncRecord(key, at, device, deleted = value == null, payload = value.orEmpty())

    private fun plan(
        local: Map<SyncKey, String> = emptyMap(),
        base: Map<SyncKey, String?> = emptyMap(),
        remote: Map<SyncKey, SyncRecord> = emptyMap(),
        now: Long = 1_000,
        device: String = "A",
        version: (SyncKey, String) -> Long? = { _, _ -> null },
    ) = SyncPlanner.plan(local, base, remote, now, device, version)

    @Test fun `new local record is pushed`() {
        val d = plan(local = mapOf(k to "x")).single()
        val push = assertIs<SyncDecision.Push>(d)
        assertEquals("x", push.record.payload)
        assertEquals(1_000, push.record.updatedAt)
        assertEquals("A", push.record.deviceId)
    }

    @Test fun `new remote record is applied`() {
        val d = plan(remote = mapOf(k to rec(value = "y"))).single()
        assertEquals(SyncDecision.Apply(LocalChange(k, "y")), d)
    }

    @Test fun `nothing to do when all three agree`() {
        val d = plan(local = mapOf(k to "x"), base = mapOf(k to fp("x")), remote = mapOf(k to rec(value = "x")))
        assertTrue(d.isEmpty())
    }

    @Test fun `only local changed pushes, only remote changed applies`() {
        val base = mapOf(k to fp("old"))
        assertIs<SyncDecision.Push>(plan(local = mapOf(k to "new"), base = base, remote = mapOf(k to rec(value = "old"))).single())
        assertEquals(
            SyncDecision.Apply(LocalChange(k, "new")),
            plan(local = mapOf(k to "old"), base = base, remote = mapOf(k to rec(value = "new"))).single(),
        )
    }

    @Test fun `local deletion becomes a tombstone and remote tombstone deletes locally`() {
        val base = mapOf(k to fp("x"))
        val push = assertIs<SyncDecision.Push>(plan(local = emptyMap(), base = base, remote = mapOf(k to rec(value = "x"))).single())
        assertTrue(push.record.deleted)
        assertEquals("", push.record.payload)
        assertEquals(
            SyncDecision.Apply(LocalChange(k, null)),
            plan(local = mapOf(k to "x"), base = base, remote = mapOf(k to rec(value = null))).single(),
        )
    }

    @Test fun `both sides made the same change converges without traffic`() {
        val d = plan(local = mapOf(k to "z"), base = mapOf(k to fp("x")), remote = mapOf(k to rec(value = "z"))).single()
        assertEquals(SyncDecision.Converged(k, "z"), d)
    }

    @Test fun `conflict goes to the newer change`() {
        val base = mapOf(k to fp("x"))
        // local change is stamped "now" (1000), remote is older.
        assertIs<SyncDecision.Push>(plan(local = mapOf(k to "L"), base = base, remote = mapOf(k to rec(value = "R", at = 500))).single())
        // remote is newer than "now".
        assertEquals(
            SyncDecision.Apply(LocalChange(k, "R")),
            plan(local = mapOf(k to "L"), base = base, remote = mapOf(k to rec(value = "R", at = 2_000))).single(),
        )
    }

    @Test fun `equal versions break the tie by device id on every device`() {
        val base = mapOf(k to fp("x"))
        val atA = plan(local = mapOf(k to "L"), base = base, remote = mapOf(k to rec(value = "R", at = 1_000, device = "B")), device = "A")
        val atB = plan(local = mapOf(k to "R"), base = base, remote = mapOf(k to rec(value = "L", at = 1_000, device = "A")), device = "B")
        assertEquals(SyncDecision.Apply(LocalChange(k, "R")), atA.single())
        assertIs<SyncDecision.Push>(atB.single())
    }

    @Test fun `first contact prefers the cloud so a fresh install never overwrites the account`() {
        val d = plan(local = mapOf(k to "defaults"), base = emptyMap(), remote = mapOf(k to rec(value = "account", at = 1)))
        assertEquals(SyncDecision.Apply(LocalChange(k, "account")), d.single())
    }

    @Test fun `intrinsic versions decide even on first contact`() {
        val progress = SyncKey(SyncKind.Progress, "p|c")
        val version: (SyncKey, String) -> Long? = { _, v -> v.removePrefix("t").toLongOrNull() }
        val newer = plan(local = mapOf(progress to "t900"), remote = mapOf(progress to rec(progress, "t800", at = 800)), version = version)
        assertEquals(900, assertIs<SyncDecision.Push>(newer.single()).record.updatedAt)
        val older = plan(local = mapOf(progress to "t700"), remote = mapOf(progress to rec(progress, "t800", at = 800)), version = version)
        assertEquals(SyncDecision.Apply(LocalChange(progress, "t800")), older.single())
    }

    @Test fun `record missing in the cloud is uploaded again, and forgotten when gone everywhere`() {
        assertIs<SyncDecision.Push>(plan(local = mapOf(k to "x"), base = mapOf(k to fp("x"))).single())
        assertEquals(SyncDecision.Drop(k), plan(base = mapOf(k to fp("x"))).single())
    }

    @Test fun `keys are independent`() {
        val d = plan(local = mapOf(k to "a", other to "b"), base = mapOf(other to fp("b")), remote = mapOf(other to rec(other, "b")))
        assertEquals(1, d.size)
        assertEquals(k, d.single().key)
    }

    @Test fun `a tombstone base with a new local value pushes the value`() {
        val d = plan(local = mapOf(k to "back"), base = mapOf(k to null), remote = mapOf(k to rec(value = null)))
        assertEquals("back", assertIs<SyncDecision.Push>(d.single()).record.payload)
    }

    @Test fun `key ids are bounded`() {
        var failed = false
        try { SyncKey(SyncKind.Profile, "") } catch (_: IllegalArgumentException) { failed = true }
        assertTrue(failed)
    }
}
