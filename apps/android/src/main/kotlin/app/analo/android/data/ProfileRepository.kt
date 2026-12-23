package app.analo.android.data

import android.content.Context
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.PolicyEditor
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.ProfileRules
import app.analo.domain.profile.ProfileSyncRules
import app.analo.domain.profile.StartScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ProfileEntry(val profile: Profile, val policy: ParentalPolicy)

data class ProfilesState(val entries: List<ProfileEntry>, val activeId: ProfileId) {
    val active: ProfileEntry get() = entries.first { it.profile.id == activeId }
    val profiles: List<Profile> get() = entries.map { it.profile }
}

/** Local profile list with per-profile policy. Atomic JSON write via commit(). */
class ProfileRepository(context: Context) {
    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ProfilesState> = _state

    private fun load(): ProfilesState {
        val raw = prefs.getString("data", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        val entries = raw?.optJSONArray("profiles")?.let { arr ->
            (0 until arr.length()).mapNotNull { runCatching { decode(arr.getJSONObject(it)) }.getOrNull() }
        }.orEmpty()
        if (entries.none { it.profile.role == ProfileRole.Administrator }) {
            // First run, or a corrupted record: always keep at least one administrator.
            val admin = ProfileEntry(Profile(ProfileId(DEFAULT_ADMIN), "Admin", ProfileRole.Administrator), ParentalPolicy())
            return ProfilesState(listOf(admin) + entries, admin.profile.id).also { persist(it) }
        }
        val active = raw?.optString("active")?.let(::ProfileId)?.takeIf { id -> entries.any { it.profile.id == id } }
        return ProfilesState(entries, active ?: entries.first().profile.id)
    }

    fun create(name: String, role: ProfileRole, avatar: Int = 0): Boolean {
        val s = _state.value
        if (!ProfileRules.canCreate(s.profiles, name)) return false
        val entry = ProfileEntry(Profile(ProfileId(UUID.randomUUID().toString()), ProfileRules.normalizeName(name), role, ProfileRules.normalizeAvatar(avatar)), ParentalPolicy())
        update { it.copy(entries = it.entries + entry) }
        return true
    }

    fun setAvatar(id: ProfileId, avatar: Int): Boolean {
        if (_state.value.entries.none { it.profile.id == id }) return false
        val a = ProfileRules.normalizeAvatar(avatar)
        update { s -> s.copy(entries = s.entries.map { if (it.profile.id == id) it.copy(profile = it.profile.copy(avatar = a)) else it }) }
        return true
    }

    fun setStartScreen(id: ProfileId, screen: StartScreen): Boolean {
        if (_state.value.entries.none { it.profile.id == id }) return false
        update { s -> s.copy(entries = s.entries.map { if (it.profile.id == id) it.copy(profile = it.profile.copy(startScreen = screen)) else it }) }
        return true
    }

    fun delete(id: ProfileId): Boolean {
        val s = _state.value
        val target = s.profiles.firstOrNull { it.id == id } ?: return false
        if (id == s.activeId || !ProfileRules.canDelete(s.profiles, target)) return false
        update { it.copy(entries = it.entries.filterNot { e -> e.profile.id == id }) }
        return true
    }

    /** Replaces one profile's policy. Callers must already have checked administrator authentication. */
    fun updatePolicy(id: ProfileId, block: (Profile, ParentalPolicy) -> ParentalPolicy): Boolean {
        val target = _state.value.entries.firstOrNull { it.profile.id == id } ?: return false
        if (!PolicyEditor.isManageable(target.profile)) return false
        update { s -> s.copy(entries = s.entries.map { if (it.profile.id == id) it.copy(policy = block(it.profile, it.policy)) else it }) }
        return true
    }

    fun setActive(id: ProfileId) {
        if (_state.value.profiles.any { it.id == id }) update { it.copy(activeId = id) }
    }

    /**
     * Applies profiles received from the account and returns the ids that are now in sync (applied, or already
     * gone for a delete). Safety rules, all enforced here rather than trusted from the cloud:
     *  - the active profile is never deleted, and never promoted to a more privileged role (that would hand the
     *    current session more rights without a PIN);
     *  - the app always keeps at least one administrator;
     *  - at most [ProfileRules.MAX_PROFILES] profiles exist.
     * Anything refused is simply not reported, so it stays pending and is retried on the next sync.
     */
    @Synchronized
    fun applySync(upserts: List<ProfileEntry>, deletes: Set<ProfileId>): Set<ProfileId> {
        val before = _state.value
        val out = ProfileSyncRules.apply(before.entries, before.activeId, upserts, deletes) { it.profile }
        if (out.entries != before.entries) update { it.copy(entries = out.entries) }
        return out.applied
    }

    private fun update(block: (ProfilesState) -> ProfilesState) {
        val next = block(_state.value)
        persist(next)
        _state.value = next
    }

    private fun persist(s: ProfilesState) {
        val json = JSONObject().put("active", s.activeId.value).put("profiles", JSONArray(s.entries.map(::encode)))
        prefs.edit().putString("data", json.toString()).commit()
    }

    private fun encode(e: ProfileEntry) = JSONObject()
        .put("id", e.profile.id.value).put("name", e.profile.name).put("role", e.profile.role.name).put("avatar", e.profile.avatar).put("start", e.profile.startScreen.name)
        .put("allowed", JSONArray(e.policy.allowed.map { it.value }))
        .put("denied", JSONArray(e.policy.denied.map { it.value }))

    private fun decode(o: JSONObject): ProfileEntry {
        fun ids(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { ContentId(a.getString(it)) }.toSet() }.orEmpty()
        return ProfileEntry(
            Profile(ProfileId(o.getString("id")), o.getString("name"), ProfileRole.valueOf(o.getString("role")), ProfileRules.normalizeAvatar(o.optInt("avatar", 0)),
                runCatching { StartScreen.valueOf(o.optString("start")) }.getOrDefault(StartScreen.Live)),
            ParentalPolicy(ids("allowed"), ids("denied")),
        )
    }

    companion object { const val DEFAULT_ADMIN = "default-admin" }
}
