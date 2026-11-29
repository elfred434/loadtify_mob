package com.elfred434.loadtify

import android.app.Application
import com.elfred434.loadtify.data.download.DownloadEngine
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase = AppDatabase.get(app)
    val settingsStore: SettingsStore = SettingsStore(app)
    val downloadEngine: DownloadEngine = DownloadEngine(app, database, settingsStore)
    val playerController: PlayerController = PlayerController(
        appContext = app,
        onTrackStarted = { trackId ->
            appScope.launch {
                database.libraryDao().incrementPlayCount(trackId)
            }
        }
    )
}

class LoadtifyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
