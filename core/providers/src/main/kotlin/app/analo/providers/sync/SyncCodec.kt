package app.analo.providers.sync

import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.StartScreen
import app.analo.domain.profile.ProfileRules
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Wire format of every synced record. Encoding is deterministic (fixed key order, sorted sets) because the planner
 * compares fingerprints. Decoding treats the cloud as untrusted input: anything malformed or out of bounds yields
 * null and the record is skipped, never partially applied.
 */
object SyncCodec {
    const val MAX_POLICY_IDS = 5_000
    private const val MAX_ID_CHARS = 256
    private const val MAX_LANGUAGE_CHARS = 16
    private const val MAX_SERIES = 20

    // ---- keys ------------------------------------------------------------------------------------------------------

    fun profileKey(id: ProfileId) = SyncKey(SyncKind.Profile, id.value)
    fun favoritesKey(id: ProfileId) = SyncKey(SyncKind.Favorites, id.value)
    fun mediaKey(id: ProfileId) = SyncKey(SyncKind.Media, id.value)
    fun seriesKey(id: ProfileId) = SyncKey(SyncKind.Series, id.value)
    fun progressKey(key: ProgressKey) = SyncKey(SyncKind.Progress, "${key.profile.value}$SEP${key.content.value}")

    private const val SEP = '|'

    /** Splits a progress key back into its parts, or null when malformed. */
    fun parseProgressKey(key: SyncKey): ProgressKey? {
        if (key.kind != SyncKind.Progress) return null
        val i = key.id.indexOf(SEP)
        if (i <= 0 || i == key.id.lastIndex) return null
        return ProgressKey(ProfileId(key.id.substring(0, i)), ContentId(key.id.substring(i + 1)))
    }

    // ---- profile ---------------------------------------------------------------------------------------------------

    fun encodeProfile(profile: Profile, policy: ParentalPolicy): String = buildJsonObject {
        put("name", profile.name)
        put("role", profile.role.name)
        put("avatar", profile.avatar)
        put("start", profile.startScreen.name)
        put("allowed", strings(policy.allowed.map { it.value }.sorted()))
        put("denied", strings(policy.denied.map { it.value }.sorted()))
    }.toString()

    fun decodeProfile(id: ProfileId, raw: String): Pair<Profile, ParentalPolicy>? = parse(raw) { o ->
        val name = ProfileRules.normalizeName(o.str("name") ?: return@parse null)
        if (name.isEmpty()) return@parse null
        val role = ProfileRole.entries.firstOrNull { it.name == o.str("role") } ?: return@parse null
        val allowed = o.ids("allowed") ?: return@parse null
        val denied = o.ids("denied") ?: return@parse null
        Profile(id, name, role, ProfileRules.normalizeAvatar((o["avatar"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 0), StartScreen.entries.firstOrNull { it.name == o.str("start") } ?: StartScreen.Live) to
            ParentalPolicy(allowed.map(::ContentId).toSet(), denied.map(::ContentId).toSet())
    }

    // ---- favorites, series -----------------------------------------------------------------------------------------

    fun encodeFavorites(f: Favorites): String = strings(f.ids.map { it.value }).toString()

    fun decodeFavorites(raw: String): Favorites? = parseArray(raw, Favorites.MAX_FAVORITES)?.let { Favorites(it.map(::ContentId).distinct()) }

    fun encodeSeries(ids: List<ContentId>): String = strings(ids.map { it.value }).toString()

    fun decodeSeries(raw: String): List<ContentId>? = parseArray(raw, MAX_SERIES)?.map(::ContentId)?.distinct()

    // ---- audio / subtitle preferences ------------------------------------------------------------------------------

    fun encodeMedia(m: MediaPreferences): String = buildJsonObject {
        put("audio", m.audioLanguage?.let(::JsonPrimitive) ?: JsonNull)
        put("subs", m.subtitleLanguage?.let(::JsonPrimitive) ?: JsonNull)
    }.toString()

    fun decodeMedia(raw: String): MediaPreferences? = parse(raw) { o ->
        fun lang(key: String): Result<String?> {
            val v = o[key] ?: return Result.success(null)
            if (v is JsonNull) return Result.success(null)
            val s = (v as? JsonPrimitive)?.contentOrNull ?: return Result.failure(IllegalArgumentException())
            return if (s.length in 1..MAX_LANGUAGE_CHARS) Result.success(s) else Result.failure(IllegalArgumentException())
        }
        val audio = lang("audio").getOrElse { return@parse null }
        val subs = lang("subs").getOrElse { return@parse null }
        MediaPreferences(audio, subs)
    }

    /** Preferences with nothing set are not synced at all (the absence of a record means "defaults"). */
    fun isDefault(m: MediaPreferences) = m.audioLanguage == null && m.subtitleLanguage == null

    // ---- progress --------------------------------------------------------------------------------------------------

    fun encodeProgress(p: PlaybackProgress): String = buildJsonObject {
        put("pos", p.positionMs)
        put("max", p.maxPositionMs)
        put("dur", p.durationMs?.let(::JsonPrimitive) ?: JsonNull)
        put("done", p.status == ProgressStatus.Completed)
        put("last", p.lastPlayedAt)
        put("hidden", p.hidden)
    }.toString()

    fun decodeProgress(key: ProgressKey, raw: String): PlaybackProgress? = parse(raw) { o ->
        fun long(name: String): Long? = (o[name] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 }
        val pos = long("pos") ?: return@parse null
        val max = long("max") ?: return@parse null
        val last = long("last") ?: return@parse null
        val dur = (o["dur"] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.let { it.longOrNull?.takeIf { d -> d >= 0 } ?: return@parse null }
        val done = (o["done"] as? JsonPrimitive)?.booleanOrNull ?: return@parse null
        val hidden = (o["hidden"] as? JsonPrimitive)?.booleanOrNull ?: return@parse null
        PlaybackProgress(key, pos, max, dur, if (done) ProgressStatus.Completed else ProgressStatus.InProgress, last, hidden)
    }

    /** Intrinsic version used to resolve conflicts: playback progress is ordered by when it was last played. */
    fun versionOf(key: SyncKey, payload: String): Long? =
        if (key.kind != SyncKind.Progress) null
        else parse(payload) { o -> (o["last"] as? JsonPrimitive)?.longOrNull }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    private fun strings(values: List<String>): JsonArray = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }

    private fun <T> parse(raw: String, block: (JsonObject) -> T?): T? =
        runCatching { block(Json.parseToJsonElement(raw).jsonObject) }.getOrNull()

    private fun parseArray(raw: String, max: Int): List<String>? = runCatching {
        val arr = Json.parseToJsonElement(raw).jsonArray
        if (arr.size > max) return null
        arr.map { e -> (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() && it.length <= MAX_ID_CHARS } ?: return null }
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.ids(key: String): List<String>? {
        if (!containsKey(key)) return emptyList()
        val arr = this[key] as? JsonArray ?: return null
        if (arr.size > MAX_POLICY_IDS) return null
        return arr.map { e -> (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() && it.length <= MAX_ID_CHARS } ?: return null }
    }
}
