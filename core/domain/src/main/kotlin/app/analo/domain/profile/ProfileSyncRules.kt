package app.analo.domain.profile

/**
 * Safety rules for applying profiles that arrive from the account. The cloud is not trusted to keep the app safe, so
 * these hold no matter what it sends:
 *  - the active profile is never deleted and never changes role; while it is a Child or Guest profile it is not changed
 *    at all (a looser policy would hand the current session more rights without a PIN);
 *  - the app always keeps at least one administrator;
 *  - at most [ProfileRules.MAX_PROFILES] profiles exist.
 * Whatever is refused is not reported as applied, so it stays pending and is retried on the next sync.
 */
object ProfileSyncRules {
    data class Outcome<E>(val entries: List<E>, val applied: Set<ProfileId>)

    fun <E> apply(
        current: List<E>,
        activeId: ProfileId,
        upserts: List<E>,
        deletes: Set<ProfileId>,
        profileOf: (E) -> Profile,
    ): Outcome<E> {
        var entries = current
        val done = HashSet<ProfileId>()
        for (u in upserts) {
            val id = profileOf(u).id
            val existing = entries.firstOrNull { profileOf(it).id == id }
            val next = if (existing != null) {
                if (id == activeId) {
                    val now = profileOf(existing)
                    // Role changes of the active profile, and any change at all while it is restricted (its policy may be
                    // loosened), wait until the profile is no longer in use.
                    if (profileOf(u).role != now.role) continue
                    if (now.isRestricted && u != existing) continue
                }
                entries.map { if (profileOf(it).id == id) u else it }
            } else {
                if (entries.size >= ProfileRules.MAX_PROFILES) continue
                entries + u
            }
            if (next.none { profileOf(it).role == ProfileRole.Administrator }) continue
            entries = next
            done += id
        }
        for (id in deletes) {
            val target = entries.firstOrNull { profileOf(it).id == id }
            if (target == null) { done += id; continue }
            if (id == activeId || !ProfileRules.canDelete(entries.map(profileOf), profileOf(target))) continue
            entries = entries.filterNot { profileOf(it).id == id }
            done += id
        }
        return Outcome(entries, done)
    }

    private fun privilege(role: ProfileRole) = when (role) {
        ProfileRole.Administrator -> 2
        ProfileRole.Standard -> 1
        ProfileRole.Guest, ProfileRole.Child -> 0
    }
}
