package app.analo.domain.profile

import app.analo.domain.catalog.ContentId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PolicyEditorTest {
    private val child = Profile(ProfileId("c"), "Kid", ProfileRole.Child)
    private val standard = Profile(ProfileId("s"), "Sam", ProfileRole.Standard)
    private val admin = Profile(ProfileId("a"), "Admin", ProfileRole.Administrator)
    private val a = ContentId("a"); private val b = ContentId("b"); private val newItem = ContentId("new")

    @Test fun `restricted profiles see only what was explicitly approved`() {
        val policy = PolicyEditor.setVisible(child, ParentalPolicy(), listOf(a, b), true)
        assertTrue(PolicyEditor.isVisible(child, policy, a))
        assertFalse(PolicyEditor.isVisible(child, policy, newItem)) // newly imported content is not auto-approved
        assertEquals(1, PolicyEditor.visibleCount(child, PolicyEditor.setVisible(child, policy, listOf(a), false), listOf(a, b)))
    }

    @Test fun `hiding removes approval and an explicit denial wins over approval`() {
        val allowed = PolicyEditor.setVisible(child, ParentalPolicy(), listOf(a), true)
        assertFalse(PolicyEditor.isVisible(child, PolicyEditor.setVisible(child, allowed, listOf(a), false), a))
        assertFalse(PolicyEditor.isVisible(child, allowed.copy(denied = setOf(a)), a))
        // Approving again clears the denial so the parent's last decision applies.
        assertTrue(PolicyEditor.isVisible(child, PolicyEditor.setVisible(child, allowed.copy(denied = setOf(a)), listOf(a), true), a))
    }

    @Test fun `open profiles see everything unless denied`() {
        val policy = PolicyEditor.setVisible(standard, ParentalPolicy(), listOf(a), false)
        assertFalse(PolicyEditor.isVisible(standard, policy, a))
        assertTrue(PolicyEditor.isVisible(standard, policy, b))
        assertTrue(PolicyEditor.isVisible(standard, PolicyEditor.setVisible(standard, policy, listOf(a), true), a))
    }

    @Test fun `administrators are not managed and policy is unchanged`() {
        val policy = ParentalPolicy(allowed = setOf(a))
        assertFalse(PolicyEditor.isManageable(admin))
        assertEquals(policy, PolicyEditor.setVisible(admin, policy, listOf(b), false))
    }

    @Test fun `forgetting unknown ids drops stale entries only`() {
        val policy = ParentalPolicy(allowed = setOf(a, b), denied = setOf(newItem))
        assertEquals(ParentalPolicy(setOf(a), emptySet()), PolicyEditor.forgetUnknown(policy, setOf(a)))
    }
}
