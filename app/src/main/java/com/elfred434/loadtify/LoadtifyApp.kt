package com.elfred434.loadtify

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.elfred434.loadtify.data.download.DownloadManager
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.PodcastProgressEntity
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.remote.HttpClients
import com.elfred434.loadtify.data.remote.SpotifyHashStore
import com.elfred434.loadtify.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(app: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        SpotifyHashStore.configure(File(app.filesDir, "spotify_hashes.json"))
    }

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
        },
        onPlayHistoryRecorded = { playEntry ->
            appScope.launch {
                database.libraryDao().insertPlayHistory(playEntry)
            }
        },
        onPodcastProgress = { guid, feedUrl, posMs, durMs ->
            appScope.launch {
                val safeDur = durMs.coerceAtLeast(0L)
                val completed = safeDur > 0L && posMs >= (safeDur * 94L) / 100L
                database.libraryDao().upsertPodcastProgress(
                    PodcastProgressEntity(
                        episodeGuid = guid,
                        feedUrl = feedUrl,
                        positionMs = if (completed) safeDur else posMs.coerceAtLeast(0L),
                        durationMs = safeDur,
                        completed = completed,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    )

    init {
        appScope.launch {
            settingsStore.settingsFlow.collectLatest { s ->
                playerController.setLoudnessNormalization(s.normalizePlaybackLoudness)
            }
        }
    }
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
