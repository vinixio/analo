package app.analo.android.data

import app.analo.domain.account.AccountError
import app.analo.domain.account.AccountResult
import app.analo.domain.sync.LocalChange
import app.analo.domain.sync.SyncDecision
import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncLimits
import app.analo.domain.sync.SyncPlanner
import app.analo.providers.sync.FirestoreRecords
import app.analo.providers.sync.SyncCodec
import app.analo.providers.sync.SyncError
import app.analo.providers.sync.SyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SyncFailure { Offline, SignedOut, Rejected, Server, NotConfigured }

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

    /** Runs one sync unless one is already running. Safe to call from anywhere, any number of times. */
    suspend fun syncNow(): SyncStatus {
        if (!lock.tryLock()) return _status.value
        try {
            _status.value = SyncStatus.Running
            val result = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { run() } }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                SyncStatus.Failed(SyncFailure.Server)
            }
            _status.value = result
            return result
        } finally {
            lock.unlock()
        }
    }

    private suspend fun run(): SyncStatus {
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
        val remoteRecords = when (val r = remote.list(creds.uid, creds.idToken)) {
            is SyncResult.Failed -> return SyncStatus.Failed(failure(r.error))
            is SyncResult.Ok -> newestPerKey(r.value)
        }
        val planned = local.snapshot()
        val base = HashMap(baseStore.load(creds.uid))
        val decisions = SyncPlanner.plan(planned, base, remoteRecords, clock(), baseStore.deviceId, SyncCodec::versionOf)

        // 1. Upload. Oversized records are skipped (and stay pending) instead of failing the whole run.
        val pushes = decisions.filterIsInstance<SyncDecision.Push>().filter { it.record.payload.length <= SyncLimits.MAX_PAYLOAD_CHARS }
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
        if ((account.state.value as? AccountState.SignedIn)?.session?.uid == creds.uid) baseStore.save(creds.uid, base)
        if (received > 0) _revision.update { it + 1 }
        return SyncStatus.Done(clock(), sent, received)
    }

    /** Removes every cloud record of the account. Part of account deletion; reports whether it fully succeeded. */
    suspend fun purgeRemote(uid: String, idToken: String): Boolean = remote.deleteAll(uid, idToken) is SyncResult.Ok

    /** Forgets what was agreed with the account (sign-out / deletion). Local data stays as it is. */
    fun forget() {
        baseStore.clearAll()
        _status.value = SyncStatus.Idle
    }

    /** Document ids are deterministic so duplicates should not exist; if they do, the newest record per key wins. */
    private fun newestPerKey(records: List<app.analo.domain.sync.SyncRecord>): Map<SyncKey, app.analo.domain.sync.SyncRecord> =
        records.groupBy { it.key }.mapValues { (_, v) -> v.maxWith(compareBy({ it.updatedAt }, { it.deviceId })) }

    private fun failure(e: SyncError) = when (e) {
        SyncError.Network -> SyncFailure.Offline
        SyncError.Unauthorized -> SyncFailure.Rejected
        SyncError.Server -> SyncFailure.Server
        SyncError.NotConfigured -> SyncFailure.NotConfigured
        SyncError.Invalid -> SyncFailure.Server
    }
}
