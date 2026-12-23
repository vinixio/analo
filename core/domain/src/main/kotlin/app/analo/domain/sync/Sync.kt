package app.analo.domain.sync

import java.security.MessageDigest

/** The kinds of data that travel with an account (docs/ACCOUNTS_AND_SYNC.md section 3). */
enum class SyncKind(val wire: String) {
    Profile("profile"),
    Favorites("favorites"),
    Media("media"),
    Series("series"),
    Progress("progress"),
    /** Household catalog layout (hide / order / number); one record with the fixed id [SyncCodec.LAYOUT_ID]. */
    Layout("layout"),
    ;

    companion object {
        fun fromWire(value: String): SyncKind? = entries.firstOrNull { it.wire == value }
    }
}

/** Identity of one synced record. [id] is opaque and bounded. */
data class SyncKey(val kind: SyncKind, val id: String) {
    init { require(id.isNotEmpty() && id.length <= MAX_ID_LENGTH) { "invalid sync id" } }

    companion object { const val MAX_ID_LENGTH = 512 }
}

/** One record as stored in the cloud. A tombstone has [deleted] = true and an empty [payload]. */
data class SyncRecord(
    val key: SyncKey,
    val updatedAt: Long,
    val deviceId: String,
    val deleted: Boolean,
    val payload: String,
) {
    /** The value this record stands for, or null for a tombstone. */
    val value: String? get() = if (deleted) null else payload
}

/** A change the planner wants applied to local storage. A null [payload] means "delete locally". */
data class LocalChange(val key: SyncKey, val payload: String?)

/** What to do with one key. */
sealed interface SyncDecision {
    val key: SyncKey

    /** Upload [record]; on success the key's base becomes the record's value. */
    data class Push(val record: SyncRecord) : SyncDecision { override val key get() = record.key }

    /** Write the remote value locally; on success the key's base becomes that value. */
    data class Apply(val change: LocalChange) : SyncDecision { override val key get() = change.key }

    /** Both sides already agree: only the base needs to be updated to [value]. */
    data class Converged(override val key: SyncKey, val value: String?) : SyncDecision

    /** Nothing exists anywhere any more: forget the base entry. */
    data class Drop(override val key: SyncKey) : SyncDecision
}

object SyncLimits {
    /** Largest payload uploaded, in UTF-8 bytes. Firestore documents hold 1 MiB; this leaves room for the envelope. */
    const val MAX_PAYLOAD_BYTES = 400_000
}

/**
 * Three-way merge of local state, the state at the last successful sync ("base") and the cloud, one key at a time.
 *
 * Local change detection compares the current local value with the base, so no store needs to track modification
 * times. The base holds only fingerprints, never data. Rules:
 *  - Only the side that changed wins when exactly one side changed.
 *  - Both changed: the newer version wins; ties go to the larger device id so every device picks the same winner.
 *    The version of a local change is [versionOf] (an intrinsic timestamp such as "last played") or else "now".
 *  - First contact with a key (no base) and both sides differ: the cloud wins, so a fresh install never overwrites
 *    the account with its defaults. Kinds with an intrinsic version still compare versions.
 *  - A local deletion becomes a tombstone; a remote tombstone deletes locally.
 *  - A record missing from the cloud while present locally is uploaded again (never lose data).
 */
object SyncPlanner {
    fun fingerprint(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun plan(
        local: Map<SyncKey, String>,
        base: Map<SyncKey, String?>,
        remote: Map<SyncKey, SyncRecord>,
        now: Long,
        deviceId: String,
        versionOf: (SyncKey, String) -> Long? = { _, _ -> null },
    ): List<SyncDecision> {
        val keys = LinkedHashSet<SyncKey>().apply { addAll(local.keys); addAll(remote.keys); addAll(base.keys) }
        return keys.mapNotNull { k -> decide(k, local[k], base.containsKey(k), base[k], remote[k], now, deviceId, versionOf) }
    }

    private fun decide(
        k: SyncKey,
        l: String?,
        hasBase: Boolean,
        baseFp: String?,
        r: SyncRecord?,
        now: Long,
        device: String,
        versionOf: (SyncKey, String) -> Long?,
    ): SyncDecision? {
        fun push(value: String?, version: Long) = SyncDecision.Push(
            SyncRecord(k, version, device, deleted = value == null, payload = value.orEmpty()),
        )
        fun versionOfLocal(): Long = l?.let { versionOf(k, it) } ?: now

        val localFp = l?.let(::fingerprint)
        val localChanged = if (hasBase) localFp != baseFp else l != null

        if (r == null) return if (l != null) push(l, versionOfLocal()) else SyncDecision.Drop(k)

        val remoteValue = r.value
        val remoteFp = remoteValue?.let(::fingerprint)
        val remoteChanged = !hasBase || remoteFp != baseFp

        if (!remoteChanged) return if (localChanged) push(l, versionOfLocal()) else null
        if (l == remoteValue) return SyncDecision.Converged(k, remoteValue)
        if (!localChanged) return SyncDecision.Apply(LocalChange(k, remoteValue))

        // Both sides changed and differ.
        val intrinsic = l?.let { versionOf(k, it) }
        val localWins = when {
            !hasBase && intrinsic == null -> false
            else -> {
                val localVersion = intrinsic ?: now
                if (localVersion != r.updatedAt) localVersion > r.updatedAt else device > r.deviceId
            }
        }
        return if (localWins) push(l, versionOfLocal()) else SyncDecision.Apply(LocalChange(k, remoteValue))
    }
}
