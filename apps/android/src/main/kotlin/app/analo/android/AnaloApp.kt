package app.analo.android

import android.app.Application
import app.analo.android.data.AccountRepository
import app.analo.android.data.AccountState
import app.analo.android.data.AnalogPrefs
import app.analo.android.data.CatalogCache
import app.analo.android.data.CatalogRepository
import app.analo.android.data.FavoritesPrefs
import app.analo.android.data.EpgRepository
import app.analo.android.data.LayoutStore
import app.analo.android.data.LocalSyncData
import app.analo.android.data.RemotePrefs
import app.analo.android.data.MediaPrefsStore
import app.analo.android.data.OkHttpJsonPoster
import app.analo.android.data.SyncBaseStore
import app.analo.android.data.SyncService
import app.analo.providers.sync.FirestoreConfig
import app.analo.providers.sync.FirestoreRecords
import app.analo.android.data.OkHttpFetcher
import app.analo.android.data.ProgressDb
import app.analo.android.data.ProgressService
import app.analo.android.data.ProfileRepository
import app.analo.android.data.ReviewStore
import app.analo.android.data.SecurityPrefs
import app.analo.android.data.SeriesPrefs
import app.analo.android.data.SourceStore
import app.analo.domain.security.AdminSecurity
import app.analo.providers.CatalogImporter
import app.analo.providers.XmltvLoader
import app.analo.android.data.EpgStore
import app.analo.android.data.EpgSync
import app.analo.android.data.EpgUrlStore
import app.analo.android.data.OkHttpStreamFetcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-wired dependencies; Hilt is deferred until the graph justifies it. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val catalog = CatalogRepository(SourceStore(app), OkHttpFetcher(), OkHttpFetcher.forCatalog(), CatalogCache(app)) { fallbackCatalog(app) }
    val analogPrefs = AnalogPrefs(app)
    val remotePrefs = RemotePrefs(app)
    val profiles = ProfileRepository(app)
    val progress = ProgressService(ProgressDb(app), System::currentTimeMillis)
    val mediaPrefs = MediaPrefsStore(app)
    val seriesPrefs = SeriesPrefs(app)
    val review = ReviewStore(app)
    val favorites = FavoritesPrefs(app)
    val layout = LayoutStore(app)
    val account = AccountRepository.create(app, BuildConfig.FIREBASE_API_KEY, BuildConfig.AUTH_BASE_OVERRIDE)
    val sync = SyncService(
        account,
        FirestoreRecords(
            FirestoreConfig(BuildConfig.FIREBASE_PROJECT_ID, BuildConfig.FIRESTORE_BASE_OVERRIDE.trim().trimEnd('/').ifEmpty { "https://firestore.googleapis.com/v1" }),
            OkHttpJsonPoster(),
            OkHttpJsonPoster(),
        ),
        LocalSyncData(profiles, favorites, mediaPrefs, seriesPrefs, progress, layout),
        SyncBaseStore(app),
        System::currentTimeMillis,
    )
    private val epgStore = EpgStore(app)
    val epg = EpgRepository({ catalog.savedSource }, CatalogImporter(OkHttpFetcher()), System::currentTimeMillis, epgStore)
    val epgSync = EpgSync(EpgUrlStore(app), catalog, epgStore, XmltvLoader(OkHttpStreamFetcher()), System::currentTimeMillis, onUpdated = { epg.invalidate() })

    /** Wall-clock based so a lockout survives process death; the admin session itself is memory-only. */
    val security = AdminSecurity(SecurityPrefs(app), System::currentTimeMillis)

    init {
        scope.launch { catalog.refresh() }
        // Refresh the XMLTV guide whenever a new catalog arrives (skipped when it is recent or no guide URL exists).
        scope.launch { catalog.snapshot.map { it.revision }.distinctUntilChanged().collect { epgSync.refresh(force = false) } }
        // Bring this device up to date with the account (if signed in) once the app is running.
        scope.launch { if (account.state.value is AccountState.SignedIn) sync.syncNow() }
    }
}

class AnaloApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
