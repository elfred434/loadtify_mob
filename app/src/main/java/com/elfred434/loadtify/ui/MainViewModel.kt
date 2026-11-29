package com.elfred434.loadtify.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.elfred434.loadtify.LoadtifyApp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.data.remote.DeezerApi
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.update.ApkInstallPreparation
import com.elfred434.loadtify.data.update.AppReleaseInfo
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.UpdateCheckResult
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ExploreUiState(
    val queryInput: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val resolvedCollection: ResolvedCollection? = null,
    val searchResults: List<ResolvedTrack> = emptyList(),
    val trendingTracks: List<ResolvedTrack> = emptyList(),
    val isTrendingLoading: Boolean = false
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableRelease: AppReleaseInfo? = null,
    val statusMessage: String? = null,
    val signatureSha256: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as LoadtifyApp).container
    private val dao = container.database.libraryDao()
    private val settingsStore = container.settingsStore
    val downloadEngine = container.downloadEngine
    val playerController = container.playerController

    val allTracks: StateFlow<List<TrackEntity>> = dao.observeAllTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<TrackEntity>> = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistWithTracks>> = dao.observePlaylistsWithTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadTasks: StateFlow<List<DownloadTaskEntity>> = dao.observeDownloadTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val playerState = playerController.state
    val ytDlpVersion = downloadEngine.ytDlpVersion

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState

    private val _updateState = MutableStateFlow(
        UpdateUiState(signatureSha256 = AppUpdater.installedSignatureSha256(application))
    )
    val updateState: StateFlow<UpdateUiState> = _updateState

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents

    private val _navigationRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigationRequest: SharedFlow<String> = _navigationRequest

    init {
        viewModelScope.launch {
            allTracks.collect { tracks ->
                playerController.syncTrackMetadata(tracks)
            }
        }
        loadTrending()
        viewModelScope.launch {
            val s = settingsStore.settingsFlow.first()
            if (s.autoCheckUpdates) {
                checkUpdates(silentIfUpToDate = true)
            }
        }
    }

    fun loadTrending() {
        viewModelScope.launch {
            _exploreState.update { it.copy(isTrendingLoading = true) }
            runCatching { DeezerApi.fetchTrendingTracks(25) }
                .onSuccess { list ->
                    _exploreState.update {
                        it.copy(trendingTracks = list, isTrendingLoading = false)
                    }
                }
                .onFailure {
                    _exploreState.update { it.copy(isTrendingLoading = false) }
                }
        }
    }

    fun updateQueryInput(value: String) {
        _exploreState.update { it.copy(queryInput = value, errorMessage = null) }
    }

    fun handleIncomingSharedText(sharedText: String) {
        val trimmed = sharedText.trim()
        if (trimmed.isBlank()) return
        _exploreState.update { it.copy(queryInput = trimmed) }
        _navigationRequest.tryEmit("search")
        submitQueryOrLink(trimmed)
    }

    fun submitQueryOrLink(rawInput: String = _exploreState.value.queryInput) {
        val input = rawInput.trim()
        if (input.isBlank()) return

        _exploreState.update {
            it.copy(
                queryInput = input,
                isLoading = true,
                errorMessage = null,
                resolvedCollection = null
            )
        }
        _navigationRequest.tryEmit("search")

        viewModelScope.launch {
            if (LinkResolver.looksLikeSupportedLink(input)) {
                runCatching {
                    LinkResolver.resolveLink(
                        rawInput = input,
                        cacheDir = downloadEngine.ytdlpCacheDir,
                        ensureYtDlpReady = downloadEngine::ensureInitialized
                    )
                }
                    .onSuccess { collection ->
                        _exploreState.update {
                            it.copy(
                                isLoading = false,
                                resolvedCollection = collection,
                                searchResults = emptyList()
                            )
                        }
                    }
                    .onFailure { e ->
                        _exploreState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = e.message ?: "Impossible de résoudre ce lien"
                            )
                        }
                    }
            } else {
                runCatching { DeezerApi.searchTracks(input, 30) }
                    .onSuccess { tracks ->
                        _exploreState.update {
                            it.copy(
                                isLoading = false,
                                resolvedCollection = null,
                                searchResults = tracks,
                                errorMessage = if (tracks.isEmpty()) "Aucun résultat pour « $input »" else null
                            )
                        }
                    }
                    .onFailure { e ->
                        _exploreState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = e.message ?: "Erreur lors de la recherche"
                            )
                        }
                    }
            }
        }
    }

    fun downloadSingle(track: ResolvedTrack) {
        viewModelScope.launch {
            val existing = dao.findExistingTrack(track.title, track.artist)
            if (existing != null && File(existing.filePath).exists()) {
                _snackbarEvents.emit("« ${track.title} » est déjà dans votre bibliothèque")
                return@launch
            }
            downloadEngine.enqueueTrack(track)
            _snackbarEvents.emit("Ajouté aux téléchargements : ${track.title}")
        }
    }

    fun downloadAll(collection: ResolvedCollection) {
        viewModelScope.launch {
            val queued = downloadEngine.enqueueCollection(collection.tracks)
            if (queued == 0) {
                _snackbarEvents.emit("Tous les titres sont déjà dans la bibliothèque")
            } else {
                _snackbarEvents.emit("$queued titre(s) ajouté(s) à la file de téléchargement")
                _navigationRequest.tryEmit("queue")
            }
        }
    }

    fun cancelDownload(taskId: String) = downloadEngine.cancelTask(taskId)
    fun retryDownload(taskId: String) = downloadEngine.retryTask(taskId)
    fun retryAllFailedDownloads() = downloadEngine.retryAllFailed()

    fun clearFinishedDownloads() {
        viewModelScope.launch {
            dao.clearFinishedTasks()
        }
    }

    fun toggleLike(track: TrackEntity) {
        viewModelScope.launch {
            dao.setLiked(track.id, !track.liked)
        }
    }

    fun refreshLyricsForTrack(track: TrackEntity) {
        viewModelScope.launch {
            _snackbarEvents.emit("Recherche des paroles synchronisées…")
            val payload = LrcLibClient.fetchLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationSec = track.durationSec
            )
            if (payload.hasAny) {
                dao.updateLyrics(track.id, payload.synced, payload.plain)
                _snackbarEvents.emit(
                    if (payload.synced.isNotBlank()) "Paroles synchronisées enregistrées !"
                    else "Paroles enregistrées !"
                )
            } else {
                _snackbarEvents.emit("Aucune parole trouvée sur LRCLIB pour ce titre")
            }
        }
    }

    fun deleteTrack(track: TrackEntity) {
        viewModelScope.launch {
            runCatching { File(track.filePath).delete() }
            if (track.coverPath.isNotBlank()) {
                runCatching { File(track.coverPath).delete() }
            }
            dao.removeTrackFromAllPlaylists(track.id)
            dao.deleteTrackById(track.id)
            _snackbarEvents.emit("Titre supprimé : ${track.title}")
        }
    }

    fun shareTrackFile(track: TrackEntity) {
        val ctx = getApplication<Application>()
        val file = File(track.filePath)
        if (!file.exists()) {
            _snackbarEvents.tryEmit("Fichier introuvable sur l'appareil")
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(
                Intent.createChooser(intent, "Partager ${track.title}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun createPlaylist(name: String, initialTrackId: String? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = dao.insertPlaylist(PlaylistEntity(name = clean))
            if (initialTrackId != null) {
                dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = id, trackId = initialTrackId))
            }
            _snackbarEvents.emit("Playlist « $clean » créée")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId))
            _snackbarEvents.emit("Ajouté à la playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.clearPlaylistRefs(playlistId)
            dao.deletePlaylist(playlistId)
            _snackbarEvents.emit("Playlist supprimée")
        }
    }

    // --- Settings & Updates ---
    fun setAudioFormat(format: AudioFormat) {
        viewModelScope.launch { settingsStore.setAudioFormat(format) }
    }

    fun setAutoFetchLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoFetchLyrics(enabled) }
    }

    fun setExportPublicMusic(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setExportToPublicMusic(enabled) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoCheckUpdates(enabled) }
    }

    fun updateYtDlpEngine() {
        viewModelScope.launch {
            _snackbarEvents.emit("Mise à jour du moteur d'extraction yt-dlp…")
            downloadEngine.updateExtractorEngine()
                .onSuccess { msg -> _snackbarEvents.emit(msg) }
                .onFailure { e -> _snackbarEvents.emit("Erreur moteur : ${e.message}") }
        }
    }

    fun checkUpdates(silentIfUpToDate: Boolean = false) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _updateState.update { it.copy(isChecking = true, statusMessage = null) }
            when (val res = AppUpdater.checkForUpdates(ctx)) {
                is UpdateCheckResult.Available -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = res.release,
                            statusMessage = "Nouvelle version ${res.release.versionName} disponible !"
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    val msg = "Loadtify est à jour (v${res.currentVersion}, build ${res.currentCode})"
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = null,
                            statusMessage = msg
                        )
                    }
                    if (!silentIfUpToDate) _snackbarEvents.emit(msg)
                }
                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(isChecking = false, statusMessage = res.message)
                    }
                    if (!silentIfUpToDate) _snackbarEvents.emit("Mise à jour : ${res.message}")
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val ctx = getApplication<Application>()
        val release = _updateState.value.availableRelease ?: return
        val asset = release.selectedAsset ?: return
        if (_updateState.value.isDownloading) return

        viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    statusMessage = "Téléchargement de ${asset.name}…"
                )
            }
            AppUpdater.downloadReleaseApk(ctx, asset) { pct ->
                _updateState.update { it.copy(downloadProgress = pct) }
            }.onSuccess { apkFile ->
                _updateState.update {
                    it.copy(isDownloading = false, downloadProgress = 100f)
                }
                when (val prep = AppUpdater.prepareInstall(ctx, apkFile)) {
                    is ApkInstallPreparation.Ready -> {
                        _updateState.update {
                            it.copy(statusMessage = "Signature vérifiée. Lancement de l'installation…")
                        }
                        ctx.startActivity(prep.installIntent)
                    }
                    is ApkInstallPreparation.NeedsUnknownSourcesPermission -> {
                        _snackbarEvents.emit(
                            "Autorisez l'installation depuis cette source puis relancez la mise à jour"
                        )
                        ctx.startActivity(prep.settingsIntent)
                    }
                    is ApkInstallPreparation.ConflictDetected -> {
                        _updateState.update { it.copy(statusMessage = prep.reason) }
                        _snackbarEvents.emit(prep.reason)
                    }
                }
            }.onFailure { e ->
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        statusMessage = "Échec du téléchargement : ${e.message}"
                    )
                }
            }
        }
    }

    val activeDownloadCount: Int
        get() = downloadTasks.value.count {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application
                MainViewModel(app)
            }
        }
    }
}
