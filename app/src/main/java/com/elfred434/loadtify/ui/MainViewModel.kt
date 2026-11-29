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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f, // 0..100
    val availableRelease: AppReleaseInfo? = null,
    val statusMessage: String? = null,
    val signatureSha256: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as LoadtifyApp).container
    private val dao = container.database.libraryDao()
    private val settingsStore = container.settingsStore
    val downloadEngine = container.downloadEngine
    val player = container.playerController

    val allTracks: StateFlow<List<TrackEntity>> = dao.observeAllTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentTracks: StateFlow<List<TrackEntity>> = allTracks
        .map { it.take(12) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<TrackEntity>> = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistWithTracks>> = dao.observePlaylistsWithTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadTasks: StateFlow<List<DownloadTaskEntity>> = dao.observeDownloadTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val ytDlpVersion: StateFlow<String> = downloadEngine.ytDlpVersion

    // Home Link / Paste State
    private val _linkInput = MutableStateFlow("")
    val linkInput: StateFlow<String> = _linkInput

    private val _isResolvingLink = MutableStateFlow(false)
    val isResolvingLink: StateFlow<Boolean> = _isResolvingLink

    private val _homeResolvedCollection = MutableStateFlow<ResolvedCollection?>(null)
    val homeResolvedCollection: StateFlow<ResolvedCollection?> = _homeResolvedCollection

    private val _linkError = MutableStateFlow<String?>(null)
    val linkError: StateFlow<String?> = _linkError

    // Search State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    private val _searchResults = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val searchResults: StateFlow<List<ResolvedTrack>> = _searchResults

    private val _resolvedCollection = MutableStateFlow<ResolvedCollection?>(null)
    val resolvedCollection: StateFlow<ResolvedCollection?> = _resolvedCollection

    // Trending / Charts State
    private val _selectedChartGenre = MutableStateFlow("all")
    val selectedChartGenre: StateFlow<String> = _selectedChartGenre

    private val _trendingTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val trendingTracks: StateFlow<List<ResolvedTrack>> = _trendingTracks

    private val _isLoadingTrending = MutableStateFlow(false)
    val isLoadingTrending: StateFlow<Boolean> = _isLoadingTrending

    // App Update State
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
                player.syncTrackMetadata(tracks)
            }
        }
        loadTrending("all")
        viewModelScope.launch {
            val s = settingsStore.settingsFlow.first()
            if (s.autoCheckUpdates) {
                checkUpdates(silentIfUpToDate = true)
            }
        }
    }

    fun loadTrending(genre: String = _selectedChartGenre.value) {
        _selectedChartGenre.value = genre
        viewModelScope.launch {
            _isLoadingTrending.value = true
            val call = runCatching {
                when (genre) {
                    "hiphop" -> DeezerApi.searchTracks("rap français hip hop", 25)
                    "afro" -> DeezerApi.searchTracks("afrobeats burna boy rema", 25)
                    "pop" -> DeezerApi.searchTracks("pop hits global", 25)
                    else -> DeezerApi.fetchTrendingTracks(25)
                }
            }
            call.onSuccess { list ->
                _trendingTracks.value = list
                _isLoadingTrending.value = false
            }.onFailure {
                _isLoadingTrending.value = false
            }
        }
    }

    fun onLinkInputChange(value: String) {
        _linkInput.value = value
        _linkError.value = null
    }

    fun dismissHomeResolved() {
        _homeResolvedCollection.value = null
    }

    fun onSearchQueryChange(value: String) {
        _searchQuery.value = value
    }

    fun dismissResolvedCollection() {
        _resolvedCollection.value = null
    }

    fun handleSharedText(sharedText: String) {
        val trimmed = sharedText.trim()
        if (trimmed.isBlank()) return
        if (LinkResolver.looksLikeSupportedLink(trimmed)) {
            _linkInput.value = trimmed
            _navigationRequest.tryEmit("home")
            resolveHomeLink(trimmed)
        } else {
            _navigationRequest.tryEmit("search")
            executeSearch(trimmed)
        }
    }

    fun resolveHomeLink(rawInput: String = _linkInput.value) {
        val input = rawInput.trim()
        if (input.isBlank()) return
        _linkInput.value = input
        _isResolvingLink.value = true
        _linkError.value = null
        _homeResolvedCollection.value = null

        viewModelScope.launch {
            if (LinkResolver.looksLikeSupportedLink(input)) {
                runCatching {
                    LinkResolver.resolveLink(
                        rawInput = input,
                        cacheDir = downloadEngine.ytdlpCacheDir,
                        ensureYtDlpReady = downloadEngine::ensureInitialized
                    )
                }.onSuccess { col ->
                    _isResolvingLink.value = false
                    _homeResolvedCollection.value = col
                }.onFailure { e ->
                    _isResolvingLink.value = false
                    _linkError.value = e.message ?: "Impossible d'analyser ce lien"
                }
            } else {
                _isResolvingLink.value = false
                _navigationRequest.tryEmit("search")
                executeSearch(input)
            }
        }
    }

    fun executeSearch(rawQuery: String = _searchQuery.value) {
        val input = rawQuery.trim()
        if (input.isBlank()) return
        _searchQuery.value = input
        _isSearching.value = true
        _resolvedCollection.value = null

        viewModelScope.launch {
            if (LinkResolver.looksLikeSupportedLink(input)) {
                runCatching {
                    LinkResolver.resolveLink(
                        rawInput = input,
                        cacheDir = downloadEngine.ytdlpCacheDir,
                        ensureYtDlpReady = downloadEngine::ensureInitialized
                    )
                }.onSuccess { col ->
                    _isSearching.value = false
                    _resolvedCollection.value = col
                    _searchResults.value = emptyList()
                }.onFailure { e ->
                    _isSearching.value = false
                    _snackbarEvents.emit(e.message ?: "Impossible d'analyser ce lien")
                }
            } else {
                runCatching { DeezerApi.searchTracks(input, 30) }
                    .onSuccess { list ->
                        _isSearching.value = false
                        _searchResults.value = list
                        if (list.isEmpty()) {
                            _snackbarEvents.emit("Aucun résultat pour « $input »")
                        }
                    }
                    .onFailure { e ->
                        _isSearching.value = false
                        _snackbarEvents.emit("Erreur recherche : ${e.message}")
                    }
            }
        }
    }

    fun enqueueDownload(track: ResolvedTrack) {
        viewModelScope.launch {
            val existing = dao.findExistingTrack(track.title, track.artist)
            if (existing != null && File(existing.filePath).exists()) {
                _snackbarEvents.emit("« ${track.title} » est déjà dans votre bibliothèque")
                return@launch
            }
            downloadEngine.enqueueTrack(track)
            _snackbarEvents.emit("Ajouté à la file : ${track.title}")
        }
    }

    fun enqueueCollection(collection: ResolvedCollection) {
        viewModelScope.launch {
            val queued = downloadEngine.enqueueCollection(collection.tracks)
            if (queued == 0) {
                _snackbarEvents.emit("Tous les titres sont déjà dans la bibliothèque")
            } else {
                _snackbarEvents.emit("$queued titre(s) ajouté(s) à la file")
            }
        }
    }

    fun retryTask(task: DownloadTaskEntity) {
        downloadEngine.retryTask(task.taskId)
    }

    fun retryAllFailedTasks() {
        downloadEngine.retryAllFailed()
    }

    fun removeTask(task: DownloadTaskEntity) {
        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
            downloadEngine.cancelTask(task.taskId)
        }
        viewModelScope.launch {
            dao.deleteTask(task.taskId)
        }
    }

    fun clearCompletedTasks() {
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

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.clearPlaylistRefs(playlistId)
            dao.deletePlaylist(playlistId)
            _snackbarEvents.emit("Playlist supprimée")
        }
    }

    // --- Settings & Engine ---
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
            _snackbarEvents.emit("Vérification du moteur yt-dlp…")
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

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application
                MainViewModel(app)
            }
        }
    }
}
