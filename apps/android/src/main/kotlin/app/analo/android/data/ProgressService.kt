package app.analo.android.data

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.progress.CheckpointWriter
import app.analo.domain.progress.ContinueWatching
import app.analo.domain.progress.FlushReason
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.PlaybackSample
import app.analo.domain.progress.ProgressActions
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ProgressStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * All progress reads and writes run on one thread, in call order, off the main thread. A flush issued on exit is
 * therefore always applied before a later read, so the UI never shows stale progress after leaving the player.
 */
class ProgressService(store: ProgressStore, clock: () -> Long) {
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "analo-progress") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val reader = store
    private val writer = CheckpointWriter(store, clock)
    private val actions = ProgressActions(store, clock)

    suspend fun begin(profile: ProfileId, content: ContentId): Long = withContext(dispatcher) { writer.begin(profile, content) }
    fun sample(sample: PlaybackSample) { scope.launch { writer.onSample(sample) } }
    fun flush(reason: FlushReason) { scope.launch { writer.flush(reason) } }
    fun end() { scope.launch { writer.end() } }

    suspend fun listForProfile(profile: ProfileId): List<PlaybackProgress> = withContext(dispatcher) { reader.listForProfile(profile) }

    suspend fun get(key: ProgressKey): PlaybackProgress? = withContext(dispatcher) { reader.get(key) }

    suspend fun continueWatching(profile: Profile, policy: ParentalPolicy): List<PlaybackProgress> =
        withContext(dispatcher) { ContinueWatching.list(reader, profile, policy) }

    /** Upserts records that arrived from the account; same single thread as every other progress access. */
    suspend fun putAll(items: List<PlaybackProgress>) = withContext(dispatcher) { items.forEach(reader::put) }

    suspend fun act(block: ProgressActions.() -> Unit) = withContext(dispatcher) { actions.block() }
}
