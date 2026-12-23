package app.analo.domain.profile

import app.analo.domain.catalog.ContentId
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackGuardTest {
    private val child = Profile(ProfileId("k"), "Kid", ProfileRole.Child)
    private val std = Profile(ProfileId("s"), "Sam", ProfileRole.Standard)
    private val x = ContentId("x")

    @Test fun `allowed item keeps playing`() =
        assertEquals(PlaybackCheck.Allowed, PlaybackGuard.recheck(child, ParentalPolicy(allowed = setOf(x)), x))

    @Test fun `hiding the playing item for a restricted profile stops playback`() {
        val allowed = ParentalPolicy(allowed = setOf(x))
        val hidden = PolicyEditor.setVisible(child, allowed, listOf(x), false)
        assertEquals(PlaybackCheck.Stop, PlaybackGuard.recheck(child, hidden, x))
    }

    @Test fun `denying the item for an open profile stops playback`() {
        val denied = PolicyEditor.setVisible(std, ParentalPolicy(), listOf(x), false)
        assertEquals(PlaybackCheck.Stop, PlaybackGuard.recheck(std, denied, x))
    }

    @Test fun `nothing selected is not playable`() =
        assertEquals(PlaybackCheck.Stop, PlaybackGuard.recheck(std, ParentalPolicy(), null))
}
