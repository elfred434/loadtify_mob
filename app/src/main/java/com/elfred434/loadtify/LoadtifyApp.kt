package com.elfred434.loadtify

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.elfred434.loadtify.data.download.DownloadEngine
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.remote.GeniusClient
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
    init {
        GeniusClient.init(app, settingsStore)
    }
    val downloadEngine: DownloadEngine = DownloadEngine(app, database, settingsStore)
    val playerController: PlayerController = PlayerController(
        appContext = app,
        ensureYtDlpReady = { downloadEngine.ensureInitialized() },
        onTrackStarted = { trackId ->
            if (!trackId.startsWith("stream:")) {
                appScope.launch {
                    database.libraryDao().incrementPlayCount(trackId)
                }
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
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .removeHeader("Referer")
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    )
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttp)
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }
}
