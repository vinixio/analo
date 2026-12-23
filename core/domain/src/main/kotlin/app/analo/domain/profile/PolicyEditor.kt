package app.analo.domain.profile

import app.analo.domain.catalog.ContentId

/**
 * Pure edits of a profile's [ParentalPolicy] made by an administrator (PRD F06). "Visible" means the profile can
 * discover and play the item, exactly as [Authorization.canAccess] decides. Approving a category only approves the
 * items it contains now: items imported later stay unapproved until a parent reviews them.
 */
object PolicyEditor {
    /** Administrators are not managed: their access is never restricted by policy. */
    fun isManageable(profile: Profile) = profile.role != ProfileRole.Administrator

    fun isVisible(profile: Profile, policy: ParentalPolicy, id: ContentId) = Authorization.canAccess(profile, policy, id)

    fun setVisible(profile: Profile, policy: ParentalPolicy, ids: Collection<ContentId>, visible: Boolean): ParentalPolicy {
        if (!isManageable(profile)) return policy
        val set = ids.toSet()
        return if (profile.isRestricted) {
            // Default-deny: visible = explicitly allowed and not denied.
            if (visible) policy.copy(allowed = policy.allowed + set, denied = policy.denied - set)
            else policy.copy(allowed = policy.allowed - set)
        } else {
            // Open profiles see everything unless explicitly denied.
            if (visible) policy.copy(denied = policy.denied - set) else policy.copy(denied = policy.denied + set)
        }
    }

    fun visibleCount(profile: Profile, policy: ParentalPolicy, ids: Collection<ContentId>) =
        ids.count { isVisible(profile, policy, it) }

    /** Drops entries for items that no longer exist in the catalog so policies do not grow without bound. */
    fun forgetUnknown(policy: ParentalPolicy, knownIds: Set<ContentId>) =
        policy.copy(allowed = policy.allowed.intersect(knownIds), denied = policy.denied.intersect(knownIds))
}
