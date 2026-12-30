package app.analo.domain.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReconnectPolicyTest {
    @Test
    fun `waits grow and then stay at the longest`() {
        assertEquals(1_000, ReconnectPolicy.delayMs(0))
        assertEquals(4_000, ReconnectPolicy.delayMs(2))
        assertEquals(30_000, ReconnectPolicy.delayMs(5))
        assertEquals(30_000, ReconnectPolicy.delayMs(500))
    }

    @Test
    fun `the error is shown only after the quick attempts`() {
        assertFalse(ReconnectPolicy.showsError(2))
        assertTrue(ReconnectPolicy.showsError(3))
    }
}
