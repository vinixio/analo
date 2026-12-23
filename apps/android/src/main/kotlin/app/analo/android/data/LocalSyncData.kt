package app.analo.android.data

import app.analo.domain.favorites.Favorites
import app.analo.domain.preferences.MediaPreferences
import app.analo.domain.profile.ProfileId
import app.analo.domain.sync.LocalChange
import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncKind
import app.analo.providers.sync.SyncCodec

/**
 * Bridge between the local stores and the sync planner. Reading builds a snapshot of every syncable value as its
 * wire payload; writing applies planner decisions through the same stores the UI uses, so every existing rule
 * (limits, normalization) still holds. Data that is absent locally means "defaults" and is not synced as a record.
 */
class LocalSyncData(
    private val profiles: ProfileRepository,
    private val favorites: FavoritesPrefs,
    private val media: MediaPrefsStore,
    private val series: SeriesPrefs,
    private val progress: ProgressService,
    private val layout: LayoutStore,
) {
    suspend fun snapshot(): Map<SyncKey, String> {
        val out = LinkedHashMap<SyncKey, String>()
        for (e in profiles.state.value.entries) {
            val id = e.profile.id
            out[SyncCodec.profileKey(id)] = SyncCodec.encodeProfile(e.profile, e.policy)
            favorites.load(id).takeIf { it.ids.isNotEmpty() }?.let { out[SyncCodec.favoritesKey(id)] = SyncCodec.encodeFavorites(it) }
            media.load(id).takeUnless(SyncCodec::isDefault)?.let { out[SyncCodec.mediaKey(id)] = SyncCodec.encodeMedia(it) }
            series.recent(id).takeIf { it.isNotEmpty() }?.let { out[SyncCodec.seriesKey(id)] = SyncCodec.encodeSeries(it) }
            progress.listForProfile(id).forEach { out[SyncCodec.progressKey(it.key)] = SyncCodec.encodeProgress(it) }
        }
        layout.state.value.takeUnless { it.isEmpty }?.let { out[SyncCodec.layoutKey()] = SyncCodec.encodeLayout(it) }
        return out
    }

    /**
     * Applies [changes] and returns the keys that are now in sync. A change is skipped (and retried next time) when
     * the local value moved since [planned] was taken, when it is invalid, or when a safety rule refuses it.
     */
    suspend fun apply(changes: List<LocalChange>, planned: Map<SyncKey, String>): Set<SyncKey> {
        val current = snapshot()
        val fresh = changes.filter { current[it.key] == planned[it.key] }
        val done = HashSet<SyncKey>()

        // Profiles first: everything else hangs off a profile id.
        val profileChanges = fresh.filter { it.key.kind == SyncKind.Profile }
        val upserts = ArrayList<ProfileEntry>()
        val deletes = HashSet<ProfileId>()
        val invalid = HashSet<SyncKey>()
        for (c in profileChanges) {
            val id = ProfileId(c.key.id)
            val raw = c.payload
            if (raw == null) deletes += id
            else SyncCodec.decodeProfile(id, raw)?.let { (p, pol) -> upserts += ProfileEntry(p, pol) } ?: run { invalid += c.key }
        }
        val applied = profiles.applySync(upserts, deletes)
        profileChanges.filter { it.key !in invalid && ProfileId(it.key.id) in applied }.forEach { done += it.key }

        val known = profiles.state.value.profiles.map { it.id }.toSet()
        val progressItems = ArrayList<app.analo.domain.progress.PlaybackProgress>()
        val progressKeys = ArrayList<SyncKey>()
        for (c in fresh) {
            val raw = c.payload
            when (c.key.kind) {
                SyncKind.Profile -> Unit
                SyncKind.Favorites -> forProfile(c, known) { id ->
                    val f = if (raw == null) Favorites() else SyncCodec.decodeFavorites(raw) ?: return@forProfile false
                    favorites.save(id, f); true
                }?.let { if (it) done += c.key }
                SyncKind.Media -> forProfile(c, known) { id ->
                    val m = if (raw == null) MediaPreferences() else SyncCodec.decodeMedia(raw) ?: return@forProfile false
                    media.save(id, m); true
                }?.let { if (it) done += c.key }
                SyncKind.Series -> forProfile(c, known) { id ->
                    val s = if (raw == null) emptyList() else SyncCodec.decodeSeries(raw) ?: return@forProfile false
                    series.replace(id, s); true
                }?.let { if (it) done += c.key }
                SyncKind.Layout -> {
                    // A single household record; a tombstone resets the layout. Malformed payloads are skipped.
                    val l = if (raw == null) app.analo.domain.layout.CatalogLayout() else SyncCodec.decodeLayout(raw)
                    if (l != null) { layout.save(l); done += c.key }
                }
                SyncKind.Progress -> {
                    // Progress rows are never deleted one by one, so a remote tombstone keeps the local row: it is reported
                    // as handled (the base records the tombstone), which makes the next run see the local row as a change
                    // and upload it again. That is the safe direction.
                    if (raw == null) { done += c.key; continue }
                    val key = SyncCodec.parseProgressKey(c.key)
                    if (key != null && raw != null && key.profile in known) {
                        SyncCodec.decodeProgress(key, raw)?.let { progressItems += it; progressKeys += c.key }
                    }
                }
            }
        }
        if (progressItems.isNotEmpty()) {
            progress.putAll(progressItems)
            done += progressKeys
        }
        return done
    }

    private inline fun forProfile(c: LocalChange, known: Set<ProfileId>, block: (ProfileId) -> Boolean): Boolean? {
        val id = ProfileId(c.key.id)
        return if (id in known) block(id) else null
    }
}
