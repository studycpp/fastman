package xuganquan.app.fastman

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import xuganquan.app.fastman.data.db.FastmanDatabase
import xuganquan.app.fastman.data.db.SiteEntity
import xuganquan.app.fastman.data.model.SiteKind
import xuganquan.app.fastman.data.prefs.SettingsRepository
import xuganquan.app.fastman.data.remote.HttpClient
import xuganquan.app.fastman.data.remote.VideoRepository
import xuganquan.app.fastman.data.backup.BackupManager
import xuganquan.app.fastman.update.UpdateManager

class FastmanApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(application: Application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: FastmanDatabase = FastmanDatabase.get(application)
    val settings: SettingsRepository = SettingsRepository(application)
    val http: HttpClient = HttpClient()
    val videoRepository: VideoRepository = VideoRepository(http)
    val backupManager: BackupManager = BackupManager(application, database, settings)
    val updateManager: UpdateManager = UpdateManager(application, http)

    init {
        scope.launch { seedSites() }
    }

    private suspend fun seedSites() {
        database.siteDao().deleteNotIn(SiteKind.entries.map { it.id })
        database.siteDao().insertAll(
            SiteKind.entries.mapIndexed { index, kind ->
                SiteEntity(
                    id = kind.id,
                    name = kind.displayName,
                    logo = kind.logo,
                    homeUrl = kind.homeUrl,
                    sortOrder = index,
                )
            },
        )
    }
}
