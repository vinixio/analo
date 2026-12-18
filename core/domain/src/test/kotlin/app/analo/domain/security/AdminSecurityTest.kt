package app.analo.domain.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AdminSecurityTest {
    private class MemoryStorage : SecurityStorage {
        var verifier: PinVerifier? = null
        var limiter = LimiterState()
        override fun loadVerifier() = verifier
        override fun saveVerifier(verifier: PinVerifier) { this.verifier = verifier }
        override fun loadLimiter() = limiter
        override fun saveLimiter(state: LimiterState) { limiter = state }
    }

    private var now = 1_000_000L
    private val storage = MemoryStorage()
    private fun security() = AdminSecurity(storage, { now }, iterations = 1_000)

    @Test fun `pin format is four to eight digits`() {
        assertTrue(PinPolicy.isValidFormat("1234"))
        assertFalse(PinPolicy.isValidFormat("123"))
        assertFalse(PinPolicy.isValidFormat("123456789"))
        assertFalse(PinPolicy.isValidFormat("12a4"))
        assertFalse(security().setPin("12"))
    }

    @Test fun `stored verifier does not contain the pin and verifies`() {
        val s = security()
        assertTrue(s.setPin("4821"))
        val v = storage.verifier!!
        assertFalse(v.hash.toString(Charsets.UTF_8).contains("4821"))
        assertTrue(PinHasher.verify("4821", v))
        assertFalse(PinHasher.verify("4822", v))
    }

    @Test fun `protected actions require the pin until unlocked and after lock or timeout`() {
        val s = security()
        assertFalse(s.requiresPin()) // no PIN configured yet
        s.setPin("1234"); s.lock()
        assertTrue(s.requiresPin())
        assertIs<PinResult.Success>(s.verify("1234"))
        assertFalse(s.requiresPin())
        now += 6 * 60_000L
        assertTrue(s.requiresPin()) // inactivity timeout
    }

    @Test fun `wrong pins lock out and the lock survives a new instance`() {
        security().setPin("1234")
        val s = security()
        s.lock()
        repeat(4) { assertIs<PinResult.Wrong>(s.verify("0000")) }
        val locked = s.verify("0000")
        assertIs<PinResult.Locked>(locked)
        assertEquals(30_000L, locked.remainingMs)
        assertIs<PinResult.Locked>(security().verify("1234")) // correct PIN still refused while locked, even after "restart"
        now += 31_000L
        assertIs<PinResult.Success>(security().verify("1234"))
        assertEquals(LimiterState(), storage.limiter)
    }

    @Test fun `lockout grows and is capped`() {
        var st = LimiterState()
        repeat(5) { st = AttemptLimiter.afterFailure(st, 0) }
        assertEquals(30_000L, st.lockedUntilMs)
        repeat(20) { st = AttemptLimiter.afterFailure(st, 0) }
        assertEquals(15 * 60_000L, st.lockedUntilMs)
    }

    @Test fun `verify without a pin reports not set`() {
        assertIs<PinResult.NotSet>(security().verify("1234"))
    }
}
