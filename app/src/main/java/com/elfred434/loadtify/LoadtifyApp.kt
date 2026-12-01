package com.elfred434.loadtify

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.elfred434.loadtify.data.download.DownloadManager
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.remote.HttpClients
import com.elfred434.loadtify.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(app: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase = AppDatabase.get(app)
    val settingsStore: SettingsStore = SettingsStore(app)
    val downloadManager: DownloadManager = DownloadManager(app, database, settingsStore)
    val playerController: PlayerController = PlayerController(
        appContext = app,
        resolveStreamUri = { song -> downloadManager.resolvePlayableStreamUri(song) },
        onLocalTrackStarted = { trackId ->
            appScope.launch {
                database.libraryDao().incrementPlayCount(trackId)
            }
        }
    )
}

class LoadtifyApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader {
        val imageHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .removeHeader("Referer")
                    .header("User-Agent", HttpClients.MOBILE_WEB_UA)
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttp)
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }
}
