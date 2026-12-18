package app.analo.android

import android.app.Application
import app.analo.android.data.AnalogPrefs
import app.analo.android.data.CatalogRepository
import app.analo.android.data.OkHttpFetcher
import app.analo.android.data.SourceStore
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.providers.CatalogImporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Hand-wired dependencies; Hilt is deferred until the graph justifies it. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val catalog = CatalogRepository(SourceStore(app), CatalogImporter(OkHttpFetcher()), ::fallbackCatalog)
    val analogPrefs = AnalogPrefs(app)

    /** Milestone 2: one local administrator profile. Profile management UI comes later. */
    val activeProfile = Profile(ProfileId("default-admin"), "Admin", ProfileRole.Administrator)
    val policy = ParentalPolicy()

    init { scope.launch { catalog.refresh() } }
}

class AnaloApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
