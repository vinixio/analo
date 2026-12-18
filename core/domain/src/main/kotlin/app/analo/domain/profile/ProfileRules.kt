package app.analo.domain.profile

/** Invariants for profile management, kept pure so they are unit-testable. */
object ProfileRules {
    const val MAX_PROFILES = 8
    const val MAX_NAME_LENGTH = 24

    fun normalizeName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)

    fun canCreate(existing: List<Profile>, name: String): Boolean {
        val n = normalizeName(name)
        return n.isNotEmpty() && existing.size < MAX_PROFILES && existing.none { it.name.equals(n, ignoreCase = true) }
    }

    /** The last administrator can never be removed, otherwise nobody could manage the app. */
    fun canDelete(existing: List<Profile>, target: Profile): Boolean =
        existing.any { it.id == target.id } &&
            !(target.role == ProfileRole.Administrator && existing.count { it.role == ProfileRole.Administrator } <= 1)
}
