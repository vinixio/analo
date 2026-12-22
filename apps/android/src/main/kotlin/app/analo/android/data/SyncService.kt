package app.analo.android.data

import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import app.analo.domain.sync.SyncDecision
import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncLimits
import app.analo.domain.sync.SyncPlanner
import app.analo.domain.sync.SyncRecord
import app.analo.providers.sync.FirestoreRecords
import app.analo.providers.sync.SyncCodec
import app.analo.providers.sync.SyncError
import app.analo.providers.sync.SyncResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SyncFailure { Offline, SignedOut, Rejected, Server, NotConfigured, OtherAccountData }

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Done(val at: Long, val sent: Int, val received: Int) : SyncStatus
    data class Failed(val reason: SyncFailure) : SyncStatus
}

/**
 * Keeps this device and the signed-in account in step (docs/ACCOUNTS_AND_SYNC.md). One run: read the cloud, read the
 * local stores, let [SyncPlanner] decide per record, upload, then apply. Local storage stays the source of truth: a
 * failed or skipped run changes nothing that cannot be retried, and signing in never grants rights by itself.
 *
 * Local data belongs to the account it first synced with. Signing in as a different account never uploads it: the
 * run stops with [SyncFailure.OtherAccountData] until the user explicitly chooses to merge ([adoptLocalData]).
 */
class SyncService(
    private val account: AccountRepository,
    private val remote: FirestoreRecords,
    private val local: LocalSyncData,
    private val baseStore: SyncBaseStore,
    private val clock: () -> Long,
) {
    private val lock = Mutex()
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status

    /** Incremented whenever a run changed local data, so screens can reload. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    @Volatile private var lastAttemptAt = 0L

    /** Bumped by [forget]; a run that started before it must not publish results or persist state afterwards. */
    @Volatile private var epoch = 0

    /**
     * Runs one sync unless one is already running. [force] is for explicit user actions; automatic triggers (app start,
     * leaving the app) are skipped when a run just finished, to save battery and Firestore reads.
     */
    suspend fun syncNow(force: Boolean = true): SyncStatus {
        if (!force && clock() - lastAttemptAt < MIN_AUTO_INTERVAL_MS) return _status.value
        if (!lock.tryLock()) return _status.value
        val myEpoch = epoch
        var finished = false
        try {
            _status.value = SyncStatus.Running
            val result = try {
                withContext(Dispatchers.IO) { run(myEpoch) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SyncStatus.Failed(SyncFailure.Server)
            }
            lastAttemptAt = clock()
            finished = true
            if (myEpoch == epoch) _status.value = result
            return result
        } finally {
            // Cancelled mid-run: never leave the screen showing "Syncing…" with a disabled button.
            if (!finished && _status.value == SyncStatus.Running) _status.value = SyncStatus.Idle
            lock.unlock()
        }
    }

    /** Runs [block] when no sync is running and holds off new ones meanwhile. Used to delete the account safely. */
    suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { block() }

    /** The user chose to merge data that belongs to a previous account into the current one. */
    suspend fun adoptLocalData(): SyncStatus {
        val uid = (account.state.value as? AccountState.SignedIn)?.session?.uid ?: return SyncStatus.Failed(SyncFailure.SignedOut)
        baseStore.setOwner(uid)
        return syncNow(force = true)
    }

    private suspend fun run(myEpoch: Int): SyncStatus {
        val creds = when (val c = account.credentials()) {
            is AccountResult.Ok -> c.value
            is AccountResult.Failed -> return SyncStatus.Failed(
                when (c.error) {
                    AccountError.Network -> SyncFailure.Offline
                    AccountError.NotConfigured -> SyncFailure.NotConfigured
                    else -> SyncFailure.SignedOut
                },
            )
        }
        val owner = baseStore.owner
        if (owner != null && owner != creds.uid) return SyncStatus.Failed(SyncFailure.OtherAccountData)

        val remoteRecords = when (val r = remote.list(creds.uid, creds.idToken)) {
            is SyncResult.Failed -> return SyncStatus.Failed(failure(r.error))
            is SyncResult.Ok -> newestPerKey(r.value)
        }
        val planned = local.snapshot()
        val base = HashMap(baseStore.load(creds.uid))
        val decisions = SyncPlanner.plan(planned, base, remoteRecords, clock(), baseStore.deviceId, SyncCodec::versionOf)

        // 1. Upload. Oversized records are skipped (and stay pending) instead of failing the whole run.
        val pushes = decisions.filterIsInstance<SyncDecision.Push>().filter { utf8Size(it.record.payload) <= SyncLimits.MAX_PAYLOAD_BYTES }
        var sent = 0
        if (pushes.isNotEmpty()) {
            when (val w = remote.write(creds.uid, creds.idToken, pushes.map { it.record })) {
                is SyncResult.Failed -> return SyncStatus.Failed(failure(w.error))
                is SyncResult.Ok -> pushes.forEach { base[it.key] = it.record.value?.let(SyncPlanner::fingerprint); sent++ }
            }
        }

        // 2. Apply what the cloud has that this device lacks.
        val changes = decisions.filterIsInstance<SyncDecision.Apply>().map { it.change }
        var received = 0
        if (changes.isNotEmpty()) {
            val done = local.apply(changes, planned)
            changes.filter { it.key in done }.forEach { c -> base[c.key] = c.payload?.let(SyncPlanner::fingerprint); received++ }
        }

        // 3. Bookkeeping only.
        decisions.forEach { d ->
            when (d) {
                is SyncDecision.Converged -> base[d.key] = d.value?.let(SyncPlanner::fingerprint)
                is SyncDecision.Drop -> base.remove(d.key)
                else -> Unit
            }
        }
        // Signed out (or deleted) while this run was in flight: do not leave state behind for an account we left.
        val stillSignedIn = (account.state.value as? AccountState.SignedIn)?.session?.uid == creds.uid
        if (stillSignedIn && myEpoch == epoch) {
            baseStore.save(creds.uid, base)
            if (owner == null) baseStore.setOwner(creds.uid)
        }
        if (received > 0) _revision.update { it + 1 }
        return SyncStatus.Done(clock(), sent, received)
    }

    /** Removes every cloud record of the account. Part of account deletion; the caller holds [exclusive]. */
    suspend fun purgeRemote(uid: String, idToken: String): Boolean = remote.deleteAll(uid, idToken) is SyncResult.Ok

    /**
     * Forgets what was agreed with the account (sign-out / deletion). Local data stays as it is. After a sign-out the
     * device still remembers which account its data belongs to; after the account is deleted it belongs to nobody.
     */
    fun forget(accountDeleted: Boolean = false) {
        epoch++
        baseStore.clearAll()
        if (accountDeleted) baseStore.clearOwner()
        _status.value = SyncStatus.Idle
    }

    /** Document ids are deterministic so duplicates should not exist; if they do, the newest record per key wins. */
    private fun newestPerKey(records: List<SyncRecord>): Map<SyncKey, SyncRecord> =
        records.groupBy { it.key }.mapValues { (_, v) -> v.maxWith(compareBy({ it.updatedAt }, { it.deviceId })) }

    private fun utf8Size(s: String) = s.toByteArray(Charsets.UTF_8).size

    private fun failure(e: SyncError) = when (e) {
        SyncError.Network -> SyncFailure.Offline
        SyncError.Unauthorized -> SyncFailure.Rejected
        SyncError.Server -> SyncFailure.Server
        SyncError.NotConfigured -> SyncFailure.NotConfigured
        SyncError.Invalid -> SyncFailure.Server
    }

    companion object { const val MIN_AUTO_INTERVAL_MS = 15_000L }
}
