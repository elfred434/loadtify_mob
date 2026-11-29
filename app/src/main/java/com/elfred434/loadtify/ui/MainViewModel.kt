package com.elfred434.loadtify.ui

import android.app.Application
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
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import kotlinx.coroutines.async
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
    val player = container.playerController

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

    val ytDlpVersion: StateFlow<String> = downloadEngine.ytDlpVersion

    // --- LinkView (`LinkScreen`) State ---
    private val _currentLinkUrl = MutableStateFlow("")
    val currentLinkUrl: StateFlow<String> = _currentLinkUrl

    private val _isResolvingLink = MutableStateFlow(false)
    val isResolvingLink: StateFlow<Boolean> = _isResolvingLink

    private val _activeCollection = MutableStateFlow<ResolvedCollection?>(null)
    val activeCollection: StateFlow<ResolvedCollection?> = _activeCollection

    private val _linkError = MutableStateFlow<String?>(null)
    val linkError: StateFlow<String?> = _linkError

    // --- Multi-Entity Search (`SearchScreen`) State ---
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError

    private val _searchTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val searchTracks: StateFlow<List<ResolvedTrack>> = _searchTracks

    private val _searchAlbums = MutableStateFlow<List<ResolvedAlbumCard>>(emptyList())
    val searchAlbums: StateFlow<List<ResolvedAlbumCard>> = _searchAlbums

    private val _searchArtists = MutableStateFlow<List<ResolvedArtistCard>>(emptyList())
    val searchArtists: StateFlow<List<ResolvedArtistCard>> = _searchArtists

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    // --- Charts State ---
    private val _chartTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val chartTracks: StateFlow<List<ResolvedTrack>> = _chartTracks

    private val _isLoadingCharts = MutableStateFlow(false)
    val isLoadingCharts: StateFlow<Boolean> = _isLoadingCharts

    // --- Discover State ---
    private val _discoverTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val discoverTracks: StateFlow<List<ResolvedTrack>> = _discoverTracks

    private val _discoverSeedLabel = MutableStateFlow("")
    val discoverSeedLabel: StateFlow<String> = _discoverSeedLabel

    private val _isLoadingDiscover = MutableStateFlow(false)
    val isLoadingDiscover: StateFlow<Boolean> = _isLoadingDiscover

    // --- Similar State ---
    private val _similarSeedTitle = MutableStateFlow("")
    val similarSeedTitle: StateFlow<String> = _similarSeedTitle

    private val _similarSeedArtist = MutableStateFlow("")
    val similarSeedArtist: StateFlow<String> = _similarSeedArtist

    private val _similarSeedCoverUrl = MutableStateFlow("")
    val similarSeedCoverUrl: StateFlow<String> = _similarSeedCoverUrl

    private val _similarTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val similarTracks: StateFlow<List<ResolvedTrack>> = _similarTracks

    private val _isLoadingSimilar = MutableStateFlow(false)
    val isLoadingSimilar: StateFlow<Boolean> = _isLoadingSimilar

    // --- In-App Update State ---
    private val _updateState = MutableStateFlow(
        UpdateUiState(signatureSha256 = AppUpdater.installedSignatureSha256(application))
    )
    val updateState: StateFlow<UpdateUiState> = _updateState

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents

    private val _navigationRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigationRequest: SharedFlow<String> = _navigationRequest

    @Volatile
    private var pendingNavigationRoute: String? = null

    fun consumePendingRoute(): String? {
        val route = pendingNavigationRoute
        pendingNavigationRoute = null
        return route
    }

    private fun requestNavigation(route: String) {
        pendingNavigationRoute = route
        _navigationRequest.tryEmit(route)
    }

    init {
        viewModelScope.launch {
            allTracks.collect { tracks ->
                player.syncTrackMetadata(tracks)
            }
        }
        loadCharts("top")
        loadDiscover("for_you")
        viewModelScope.launch {
            val s = settingsStore.settingsFlow.first()
            if (s.autoCheckUpdates) {
                checkUpdates(silentIfUpToDate = true)
            }
        }
    }

    /**
     * Unified Downtify query/link dispatcher (`TopBar` + `HomeScreen` hero + Android Share):
     * - Links navigate directly to `link` (`LinkScreen`)
     * - Queries navigate to `search` (`SearchScreen`)
     */
    fun submitQueryOrLink(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return
        if (LinkResolver.looksLikeSupportedLink(trimmed)) {
            openLink(trimmed)
        } else {
            requestNavigation("search")
            executeSearch(trimmed)
        }
    }

    fun handleSharedText(sharedText: String) {
        submitQueryOrLink(sharedText)
    }

    fun openLink(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isBlank()) return
        _currentLinkUrl.value = url
        _isResolvingLink.value = true
        _linkError.value = null
        _activeCollection.value = null
        requestNavigation("link")

        viewModelScope.launch {
            runCatching {
                LinkResolver.resolveLink(
                    rawInput = url,
                    cacheDir = downloadEngine.ytdlpCacheDir,
                    ensureYtDlpReady = downloadEngine::ensureInitialized
                )
            }.onSuccess { col ->
                _isResolvingLink.value = false
                _activeCollection.value = col
            }.onFailure { e ->
                _isResolvingLink.value = false
                _linkError.value = e.message ?: "Impossible d'analyser ce lien"
            }
        }
    }

    fun retryCurrentLink() {
        val url = _currentLinkUrl.value
        if (url.isNotBlank()) openLink(url)
    }

    fun openAlbumCard(album: ResolvedAlbumCard) {
        val url = album.sourceUrl.ifBlank { "https://www.deezer.com/album/${album.id}" }
        openLink(url)
    }

    fun openArtistCard(artist: ResolvedArtistCard) {
        val url = artist.sourceUrl.ifBlank { "https://www.deezer.com/artist/${artist.id}" }
        openLink(url)
    }

    fun executeSearch(rawQuery: String = _searchQuery.value) {
        val input = rawQuery.trim()
        if (input.isBlank()) return
        if (LinkResolver.looksLikeSupportedLink(input)) {
            openLink(input)
            return
        }

        _searchQuery.value = input
        _isSearching.value = true
        _searchError.value = null
        _recentSearches.update { prev ->
            (listOf(input) + prev.filterNot { it.equals(input, ignoreCase = true) }).take(10)
        }

        viewModelScope.launch {
            val tracksDef = async { runCatching { DeezerApi.searchTracks(input, 30) }.getOrDefault(emptyList()) }
            val albumsDef = async { runCatching { DeezerApi.searchAlbums(input, 14) }.getOrDefault(emptyList()) }
            val artistsDef = async { runCatching { DeezerApi.searchArtists(input, 10) }.getOrDefault(emptyList()) }

            val tracks = tracksDef.await()
            val albums = albumsDef.await()
            val artists = artistsDef.await()

            _searchTracks.value = tracks
            _searchAlbums.value = albums
            _searchArtists.value = artists
            _isSearching.value = false

            if (tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
                _searchError.value = "Aucun résultat trouvé pour « $input »."
            }
        }
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
    }

    fun loadCharts(category: String = "top") {
        viewModelScope.launch {
            _isLoadingCharts.value = true
            val res = runCatching {
                when (category) {
                    "pop" -> DeezerApi.searchTracks("pop hits global 2026", 30)
                    "rap" -> DeezerApi.searchTracks("rap français hip hop hits", 30)
                    "afro" -> DeezerApi.searchTracks("afrobeats burna boy rema asake", 30)
                    "dance" -> DeezerApi.searchTracks("dance club electro hits", 30)
                    else -> DeezerApi.fetchTrendingTracks(30)
                }
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) {
                _chartTracks.value = res
            }
            _isLoadingCharts.value = false
        }
    }

    fun loadDiscover(mood: String = "for_you") {
        viewModelScope.launch {
            _isLoadingDiscover.value = true
            val topLocalArtists = allTracks.value
                .groupBy { it.artist }
                .entries
                .sortedByDescending { (_, list) -> list.sumOf { it.playCount + 1 } }
                .map { it.key }
                .filter { it.isNotBlank() && !it.equals("Artiste inconnu", ignoreCase = true) }

            val res = runCatching {
                when (mood) {
                    "afrobeats" -> {
                        _discoverSeedLabel.value = ""
                        DeezerApi.searchTracks("afrobeats amapiano hits", 25)
                    }
                    "french_rap" -> {
                        _discoverSeedLabel.value = ""
                        DeezerApi.searchTracks("rap fr nouveautés", 25)
                    }
                    "chill" -> {
                        _discoverSeedLabel.value = ""
                        DeezerApi.searchTracks("chill r&b soul late night", 25)
                    }
                    "electro" -> {
                        _discoverSeedLabel.value = ""
                        DeezerApi.searchTracks("melodic house electronic", 25)
                    }
                    else -> {
                        val seedArtist = topLocalArtists.firstOrNull()
                        if (seedArtist != null) {
                            _discoverSeedLabel.value = seedArtist
                            DeezerApi.findSimilarTracks(artist = seedArtist, title = "", limit = 25)
                        } else {
                            _discoverSeedLabel.value = ""
                            DeezerApi.fetchTrendingTracks(25)
                        }
                    }
                }
            }.getOrDefault(emptyList())

            _discoverTracks.value = res
            _isLoadingDiscover.value = false
        }
    }

    fun openSimilarForResolvedTrack(track: ResolvedTrack) {
        _similarSeedTitle.value = track.title
        _similarSeedArtist.value = track.artist
        _similarSeedCoverUrl.value = track.coverUrl
        requestNavigation("similar")
        fetchSimilarInternal(artist = track.artist, title = track.title)
    }

    fun openSimilarForLibraryTrack(track: TrackEntity) {
        _similarSeedTitle.value = track.title
        _similarSeedArtist.value = track.artist
        _similarSeedCoverUrl.value = track.coverPath.ifBlank { track.coverUrl }
        requestNavigation("similar")
        fetchSimilarInternal(artist = track.artist, title = track.title)
    }

    fun searchSimilarByQuery(rawQuery: String) {
        val q = rawQuery.trim()
        if (q.isBlank()) return
        viewModelScope.launch {
            _isLoadingSimilar.value = true
            val seed = runCatching { DeezerApi.searchTracks(q, 1).firstOrNull() }.getOrNull()
            if (seed != null) {
                _similarSeedTitle.value = seed.title
                _similarSeedArtist.value = seed.artist
                _similarSeedCoverUrl.value = seed.coverUrl
                val list = runCatching {
                    DeezerApi.findSimilarTracks(artist = seed.artist, title = seed.title, limit = 25)
                }.getOrDefault(emptyList())
                _similarTracks.value = list
            } else {
                _similarSeedTitle.value = q
                _similarSeedArtist.value = ""
                _similarSeedCoverUrl.value = ""
                _similarTracks.value = runCatching { DeezerApi.searchTracks(q, 25) }.getOrDefault(emptyList())
            }
            _isLoadingSimilar.value = false
        }
    }

    private fun fetchSimilarInternal(artist: String, title: String) {
        viewModelScope.launch {
            _isLoadingSimilar.value = true
            val list = runCatching {
                DeezerApi.findSimilarTracks(artist = artist, title = title, limit = 25)
            }.getOrDefault(emptyList())
            _similarTracks.value = list
            _isLoadingSimilar.value = false
        }
    }

    private suspend fun ensureLocalPlaylistForCollection(collection: ResolvedCollection): Long {
        val cleanName = collection.title.trim().ifBlank { "Playlist importée" }
        val existing = dao.findExistingPlaylist(
            sourceUrl = collection.sourceUrl.trim(),
            name = cleanName
        )
        return if (existing != null) {
            dao.updatePlaylistMetadata(
                playlistId = existing.playlistId,
                name = cleanName,
                coverUrl = collection.coverUrl.ifBlank { existing.coverUrl },
                sourceUrl = collection.sourceUrl.ifBlank { existing.sourceUrl }
            )
            existing.playlistId
        } else {
            dao.insertPlaylist(
                PlaylistEntity(
                    name = cleanName,
                    coverUrl = collection.coverUrl,
                    sourceUrl = collection.sourceUrl
                )
            )
        }
    }

    // --- Downloads ---
    fun enqueueDownload(track: ResolvedTrack) {
        viewModelScope.launch {
            val existing = dao.findExistingTrack(track.title, track.artist)
            if (existing != null && File(existing.filePath).exists()) {
                _snackbarEvents.emit("« ${track.title} » est déjà dans votre bibliothèque")
                return@launch
            }
            downloadEngine.enqueueTrack(
                track = track,
                releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
            )
            _snackbarEvents.emit("Titre simple ajouté à la file : ${track.title}")
        }
    }

    fun enqueueSingleFromActiveCollection(track: ResolvedTrack) {
        val col = _activeCollection.value
        if (col == null) {
            enqueueDownload(track)
            return
        }
        enqueueSelectionFromCollection(col, listOf(track))
    }

    fun enqueueSelectionFromActiveCollection(tracks: List<ResolvedTrack>) {
        val col = _activeCollection.value
        if (col == null) {
            enqueueTrackList(tracks)
            return
        }
        enqueueSelectionFromCollection(col, tracks)
    }

    private fun enqueueSelectionFromCollection(
        collection: ResolvedCollection,
        tracks: List<ResolvedTrack>
    ) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val category = ReleaseClassifier.releaseCategoryForCollectionKind(collection.kind)
            val targetPlaylistId = if (collection.kind == "playlist") {
                ensureLocalPlaylistForCollection(collection)
            } else null

            val queued = downloadEngine.enqueueCollection(
                tracks = tracks,
                targetPlaylistId = targetPlaylistId,
                releaseCategory = category
            )
            val msg = when {
                collection.kind == "playlist" && queued > 0 ->
                    "Playlist « ${collection.title} » · $queued titre(s) en téléchargement"
                collection.kind == "playlist" ->
                    "Playlist « ${collection.title} » mise à jour dans vos Playlists"
                collection.kind == "album" && queued > 0 ->
                    "Album « ${collection.title} » · $queued titre(s) en téléchargement"
                queued == 0 ->
                    "Déjà dans votre bibliothèque"
                tracks.size == 1 ->
                    "Titre simple ajouté : ${tracks.first().title}"
                else ->
                    "$queued titre(s) ajouté(s) à la file"
            }
            _snackbarEvents.emit(msg)
        }
    }

    fun enqueueTrackList(tracks: List<ResolvedTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val queued = downloadEngine.enqueueCollection(
                tracks = tracks,
                releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
            )
            if (queued == 0) {
                _snackbarEvents.emit("Ces titres sont déjà dans votre bibliothèque")
            } else {
                _snackbarEvents.emit("$queued titre(s) ajouté(s) à la file")
            }
        }
    }

    fun enqueueCollection(collection: ResolvedCollection) {
        enqueueSelectionFromCollection(collection, collection.tracks)
    }

    fun addCollectionToPlaylists(collection: ResolvedCollection) {
        viewModelScope.launch {
            val playlistId = ensureLocalPlaylistForCollection(collection)
            val queued = downloadEngine.enqueueCollection(
                tracks = collection.tracks,
                targetPlaylistId = playlistId,
                releaseCategory = ReleaseClassifier.CATEGORY_PLAYLIST
            )
            _snackbarEvents.emit(
                buildString {
                    append("Playlist « ${collection.title} » enregistrée dans Playlists")
                    if (queued > 0) append(" · $queued titre(s) en téléchargement")
                }
            )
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

    // --- Library & Cover/Lyrics Repair ---
    fun toggleLike(track: TrackEntity) {
        viewModelScope.launch {
            dao.setLiked(track.id, !track.liked)
        }
    }

    fun repairTrackCover(track: TrackEntity) {
        viewModelScope.launch {
            _snackbarEvents.emit("Recherche de la vraie pochette d'album pour « ${track.title} »…")
            downloadEngine.repairTrackCoverAndTags(track)
                .onSuccess { updated ->
                    _snackbarEvents.emit("Pochette & album mis à jour : ${updated.album}")
                }
                .onFailure { e ->
                    _snackbarEvents.emit(e.message ?: "Impossible de mettre à jour la pochette")
                }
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
