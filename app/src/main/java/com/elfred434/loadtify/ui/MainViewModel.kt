package com.elfred434.loadtify.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.elfred434.loadtify.AppContainer
import com.elfred434.loadtify.LoadtifyApp
import com.elfred434.loadtify.data.download.BatchEnqueueSummary
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.PlaylistWithOrderedTracks
import com.elfred434.loadtify.data.local.PodcastSubEntity
import com.elfred434.loadtify.data.local.QueueTaskEntity
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.data.local.WatchItemEntity
import com.elfred434.loadtify.data.remote.DeezerClient
import com.elfred434.loadtify.data.remote.ItunesClient
import com.elfred434.loadtify.data.remote.LyricsEngine
import com.elfred434.loadtify.data.remote.PodcastRepository
import com.elfred434.loadtify.data.remote.SpotifyClient
import com.elfred434.loadtify.data.remote.UrlAndCsvResolver
import com.elfred434.loadtify.data.remote.YouTubeMusicClient
import com.elfred434.loadtify.data.update.ApkInstallPreparation
import com.elfred434.loadtify.data.update.AppReleaseInfo
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.UpdateCheckResult
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.LyricsPayload
import com.elfred434.loadtify.model.PodcastEpisode
import com.elfred434.loadtify.model.PodcastShow
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class LocalAlbumGroup(
    val key: String,
    val name: String,
    val artist: String,
    val year: String,
    val releaseKind: ReleaseKind,
    val tracks: List<TrackEntity>
) {
    val artworkModel: Any?
        get() = tracks.firstNotNullOfOrNull { it.bestArtworkModel }
}

data class LocalArtistGroup(
    val name: String,
    val tracks: List<TrackEntity>,
    val albumCount: Int
) {
    val artworkModel: Any?
        get() = tracks.firstNotNullOfOrNull { it.bestArtworkModel }
}

data class SearchUiState(
    val query: String = "",
    val tab: Int = 0, // 0=Songs, 1=Albums, 2=Artists, 3=Lyrics Finder
    val isLoading: Boolean = false,
    val songs: List<CatalogSong> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val artists: List<CatalogArtist> = emptyList(),
    val lyricsMatches: List<CatalogSong> = emptyList(),
    val error: String = ""
)

data class LinkUiState(
    val inputUrl: String = "",
    val isLoading: Boolean = false,
    val resolved: ResolvedLink? = null,
    val error: String = ""
)

data class DiscoverUiState(
    val isLoading: Boolean = false,
    val countryTopSongs: List<CatalogSong> = emptyList(),
    val globalTopSongs: List<CatalogSong> = emptyList(),
    val topAlbums: List<CatalogAlbum> = emptyList(),
    val similarSeedArtist: String = "",
    val similarArtists: List<CatalogArtist> = emptyList(),
    val similarSongs: List<CatalogSong> = emptyList(),
    val isSimilarLoading: Boolean = false
)

data class PodcastUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val searchResults: List<PodcastShow> = emptyList(),
    val activeShow: PodcastShow? = null,
    val activeEpisodes: List<PodcastEpisode> = emptyList(),
    val isShowLoading: Boolean = false
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloadingApk: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableRelease: AppReleaseInfo? = null,
    val statusMessage: String = "",
    val downloadedApk: File? = null
)

class MainViewModel(
    app: Application,
    val container: AppContainer
) : AndroidViewModel(app) {

    private val dao get() = container.database.libraryDao()
    val downloadManager get() = container.downloadManager
    val playerController get() = container.playerController
    val settingsStore get() = container.settingsStore

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents

    val settings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val activeTracks: StateFlow<List<TrackEntity>> = dao.observeActiveTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashTracks: StateFlow<List<TrackEntity>> = dao.observeTrashTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<TrackEntity>> = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val queueTasks: StateFlow<List<QueueTaskEntity>> = dao.observeQueueTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchItems: StateFlow<List<WatchItemEntity>> = dao.observeWatchItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val podcastSubs: StateFlow<List<PodcastSubEntity>> = dao.observePodcastSubs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlistsWithTracks: StateFlow<List<PlaylistWithOrderedTracks>> = combine(
        dao.observePlaylists(),
        dao.observeAllPlaylistCrossRefs(),
        activeTracks
    ) { playlists, refs, tracks ->
        val trackMap = tracks.associateBy { it.id }
        val refsByPlaylist = refs.groupBy { it.playlistId }
        playlists.map { pl ->
            val ordered = refsByPlaylist[pl.playlistId]
                .orEmpty()
                .sortedWith(compareBy<PlaylistTrackCrossRef> { it.position }.thenBy { it.addedAt })
                .mapNotNull { trackMap[it.trackId] }
            PlaylistWithOrderedTracks(playlist = pl, tracks = ordered)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localAlbums: StateFlow<List<LocalAlbumGroup>> = activeTracks.combine(settings) { tracks, _ ->
        tracks
            .groupBy { t ->
                val albName = t.album.trim().ifBlank { "${t.title} (Single)" }
                val albArtist = t.albumArtist.trim().ifBlank { t.artist }
                "${SongIdentity.normalizeToken(albArtist)}::${SongIdentity.normalizeToken(albName)}"
            }
            .map { (key, list) ->
                val sorted = list.sortedWith(compareBy<TrackEntity> { it.discNumber }.thenBy {
                    if (it.trackNumber > 0) it.trackNumber else 999
                }.thenBy { it.title })
                val first = sorted.first()
                val albName = first.album.ifBlank { "${first.title} (Single)" }
                val kind = ReleaseKind.fromCode(
                    raw = first.releaseKind,
                    trackCount = sorted.size,
                    albumTitle = first.album,
                    trackTitle = first.title
                )
                LocalAlbumGroup(
                    key = key,
                    name = albName,
                    artist = first.albumArtist.ifBlank { first.artist },
                    year = sorted.firstNotNullOfOrNull { it.releaseYear.takeIf(String::isNotBlank) }.orEmpty(),
                    releaseKind = kind,
                    tracks = sorted
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localArtists: StateFlow<List<LocalArtistGroup>> = activeTracks.combine(settings) { tracks, _ ->
        tracks
            .groupBy { SongIdentity.primaryArtistToken(it.artist) }
            .filterKeys { it.isNotBlank() }
            .map { (_, list) ->
                val displayName = list.first().artist.substringBefore(",").trim().ifBlank { list.first().artist }
                val distinctAlbums = list.map { it.album.lowercase() }.filter { it.isNotBlank() }.distinct().size
                LocalArtistGroup(
                    name = displayName,
                    tracks = list,
                    albumCount = distinctAlbums.coerceAtLeast(1)
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState

    private val _linkState = MutableStateFlow(LinkUiState())
    val linkState: StateFlow<LinkUiState> = _linkState

    private val _discoverState = MutableStateFlow(DiscoverUiState())
    val discoverState: StateFlow<DiscoverUiState> = _discoverState

    private val _podcastState = MutableStateFlow(PodcastUiState())
    val podcastState: StateFlow<PodcastUiState> = _podcastState

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState

    private val _catalogAlbumDetail = MutableStateFlow<CatalogAlbum?>(null)
    val catalogAlbumDetail: StateFlow<CatalogAlbum?> = _catalogAlbumDetail

    private val _catalogArtistDetail = MutableStateFlow<CatalogArtist?>(null)
    val catalogArtistDetail: StateFlow<CatalogArtist?> = _catalogArtistDetail

    private val _isDetailLoading = MutableStateFlow(false)
    val isDetailLoading: StateFlow<Boolean> = _isDetailLoading

    init {
        loadDiscoverAndCharts()
    }

    fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    // --- Song Library State Helpers (Zero Redownload UI Badges) ---
    fun isSongInLibrary(song: CatalogSong, library: List<TrackEntity>): TrackEntity? =
        downloadManager.matchInTrackList(library, song)

    fun isSongInQueue(song: CatalogSong, tasks: List<QueueTaskEntity>): QueueTaskEntity? {
        val spId = song.spotifyId.ifBlank { SongIdentity.extractSpotifyTrackId(song.sourceUrl) }
        val ytId = song.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(song.sourceUrl) }
        val key = song.songKey
        return tasks.firstOrNull { t ->
            (t.status == TaskState.QUEUED || t.status == TaskState.DOWNLOADING) &&
                SongIdentity.isSameRecording(
                    spotifyIdA = spId,
                    spotifyIdB = t.spotifyId,
                    isrcA = song.isrc,
                    isrcB = t.isrc,
                    youtubeIdA = ytId,
                    youtubeIdB = t.youtubeId,
                    songKeyA = key,
                    songKeyB = t.songKey,
                    durationSecA = song.durationSec,
                    durationSecB = t.durationSec
                )
        }
    }

    // --- Link & CSV Resolution (`LinkView.vue`) ---
    fun setLinkInput(value: String) {
        _linkState.update { it.copy(inputUrl = value) }
    }

    fun resolveUrl(rawUrl: String) {
        val clean = UrlAndCsvResolver.extractMusicUrl(rawUrl)
        if (clean.isBlank()) return
        _linkState.update { it.copy(inputUrl = clean, isLoading = true, error = "") }
        viewModelScope.launch {
            UrlAndCsvResolver.resolveUrl(clean)
                .onSuccess { resolved ->
                    _linkState.update { it.copy(isLoading = false, resolved = resolved, error = "") }
                }
                .onFailure { err ->
                    _linkState.update {
                        it.copy(isLoading = false, error = err.message ?: "Impossible de résoudre ce lien.")
                    }
                }
        }
    }

    fun importCsvFromUri(context: Context, uri: Uri) {
        _linkState.update { it.copy(isLoading = true, error = "") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "Import CSV"
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Impossible de lire ce fichier CSV.")
                UrlAndCsvResolver.parsePlaylistCsv(text, fileName).getOrThrow()
            }.onSuccess { resolved ->
                _linkState.update { it.copy(isLoading = false, resolved = resolved, error = "") }
                emitToast("CSV importé : ${resolved.tracks.size} titres détectés")
            }.onFailure { err ->
                _linkState.update { it.copy(isLoading = false, error = err.message ?: "CSV invalide") }
            }
        }
    }

    fun downloadResolvedCollection(
        resolved: ResolvedLink,
        selectedSongs: List<CatalogSong> = resolved.tracks,
        createLocalPlaylist: Boolean = resolved.kind == LinkKind.PLAYLIST,
        compileAsAlbum: Boolean = false,
        forceRedownload: Boolean = false
    ) {
        if (selectedSongs.isEmpty()) return
        viewModelScope.launch {
            val playlistId = if (createLocalPlaylist) {
                downloadManager.getOrCreateLocalPlaylist(
                    name = resolved.title,
                    sourceUrl = resolved.sourceUrl,
                    spotifyId = if (resolved.provider == "spotify") resolved.id else "",
                    coverUrl = resolved.coverUrl,
                    expectedCount = resolved.tracks.size,
                    isAlbumMode = compileAsAlbum
                ).playlistId
            } else {
                0L
            }

            val summary = downloadManager.enqueueBatch(
                songs = selectedSongs,
                targetPlaylistId = playlistId,
                compileAsAlbumName = if (compileAsAlbum) resolved.title else "",
                forceRedownload = forceRedownload
            )
            emitSummaryToast(summary, playlistName = if (createLocalPlaylist) resolved.title else "")
        }
    }

    fun downloadCatalogSong(song: CatalogSong, targetPlaylistId: Long = 0L) {
        viewModelScope.launch {
            val summary = downloadManager.enqueueSingle(song, targetPlaylistId = targetPlaylistId)
            emitSummaryToast(summary)
        }
    }

    fun playOrStreamSong(song: CatalogSong) {
        val local = isSongInLibrary(song, activeTracks.value)
        if (local != null) {
            playerController.playLocalTracks(listOf(local), 0)
        } else {
            playerController.streamCatalogSong(song) { err -> emitToast(err) }
        }
    }

    private fun emitSummaryToast(summary: BatchEnqueueSummary, playlistName: String = "") {
        val parts = mutableListOf<String>()
        if (summary.queuedNew > 0) parts += "${summary.queuedNew} en téléchargement"
        if (summary.linkedExisting > 0) {
            parts += if (playlistName.isNotBlank()) {
                "${summary.linkedExisting} déjà locaux liés à « $playlistName »"
            } else {
                "${summary.linkedExisting} liés directement"
            }
        }
        if (summary.attachedInFlight > 0) parts += "${summary.attachedInFlight} déjà en file"
        if (summary.skippedAlreadyInLibrary > 0) parts += "Déjà dans votre bibliothèque"
        if (parts.isNotEmpty()) emitToast(parts.joinToString(" · "))
    }

    // --- Catalog Search (`SearchView.vue` + Lyrics Finder) ---
    fun updateSearchQuery(q: String) {
        _searchState.update { it.copy(query = q) }
    }

    fun setSearchTab(tab: Int) {
        _searchState.update { it.copy(tab = tab) }
        if (_searchState.value.query.isNotBlank()) performSearch()
    }

    fun performSearch() {
        val q = _searchState.value.query.trim()
        if (q.isBlank()) return
        // If user pasted a direct link into Search, resolve it straight in LinkScreen!
        if (q.startsWith("http://") || q.startsWith("https://") || q.startsWith("spotify:")) {
            resolveUrl(q)
            return
        }

        _searchState.update { it.copy(isLoading = true, error = "") }
        viewModelScope.launch {
            runCatching {
                when (_searchState.value.tab) {
                    3 -> {
                        val customToken = settings.value.customGeniusToken
                        val matches = LyricsEngine.searchSongsByLyrics(q, customToken)
                        _searchState.update { it.copy(isLoading = false, lyricsMatches = matches) }
                    }
                    else -> {
                        val songsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchSongs(q, 22).ifEmpty { DeezerClient.searchSongs(q, 20) }
                        }
                        val albumsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchAlbums(q, 14).ifEmpty { DeezerClient.searchAlbums(q, 14) }
                        }
                        val artistsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchArtists(q, 10)
                        }
                        _searchState.update {
                            it.copy(
                                isLoading = false,
                                songs = songsDef.await(),
                                albums = albumsDef.await(),
                                artists = artistsDef.await()
                            )
                        }
                    }
                }
            }.onFailure { err ->
                _searchState.update { it.copy(isLoading = false, error = err.message ?: "Erreur de recherche") }
            }
        }
    }

    // --- Catalog Album & Artist Drill-Down (`AlbumView.vue` & `ArtistView.vue`) ---
    fun openCatalogAlbum(album: CatalogAlbum, onLoaded: () -> Unit) {
        _isDetailLoading.value = true
        onLoaded()
        viewModelScope.launch {
            val full = when {
                album.tracks.isNotEmpty() -> album
                album.id.startsWith("MPREb_") -> YouTubeMusicClient.getAlbum(album.id)
                album.id.startsWith("dz:") -> DeezerClient.getAlbum(album.id)
                album.provider == "spotify" || album.id.length == 22 -> {
                    SpotifyClient.resolveAlbumLink(album.id)?.let { res ->
                        album.copy(tracks = res.tracks, year = res.releaseYear.ifBlank { album.year })
                    }
                }
                else -> null
            } ?: album
            _catalogAlbumDetail.value = full
            _isDetailLoading.value = false
        }
    }

    fun openCatalogArtist(artist: CatalogArtist, onLoaded: () -> Unit) {
        _isDetailLoading.value = true
        onLoaded()
        viewModelScope.launch {
            val full = when {
                artist.topSongs.isNotEmpty() && artist.releases.isNotEmpty() -> artist
                artist.id.startsWith("UC") -> YouTubeMusicClient.getArtist(artist.id)
                artist.id.startsWith("dz:") -> DeezerClient.getArtist(artist.id)
                artist.provider == "spotify" || artist.id.length == 22 -> {
                    SpotifyClient.resolveArtistLink(artist.id)?.let { res ->
                        artist.copy(
                            headerUrl = res.coverUrl,
                            topSongs = res.tracks,
                            releases = res.albums,
                            relatedArtists = res.relatedArtists
                        )
                    }
                }
                else -> null
            } ?: artist
            _catalogArtistDetail.value = full
            _isDetailLoading.value = false
        }
    }

    // --- Playlist Management ---
    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            downloadManager.getOrCreateLocalPlaylist(name.trim())
            emitToast("Playlist « ${name.trim()} » créée")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.deletePlaylist(playlistId)
            emitToast("Playlist supprimée")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            if (dao.isTrackInPlaylist(playlistId, trackId)) {
                emitToast("Déjà présent dans cette playlist")
                return@launch
            }
            val nextPos = dao.getMaxPositionInPlaylist(playlistId) + 1
            dao.upsertPlaylistTrack(PlaylistTrackCrossRef(playlistId, trackId, nextPos))
            downloadManager.writePlaylistM3uFile(playlistId)
            emitToast("Ajouté à la playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.removeTrackFromPlaylist(playlistId, trackId)
            downloadManager.writePlaylistM3uFile(playlistId)
        }
    }

    // --- Track Likes, Trash, Metadata & Lyrics Picker ---
    fun toggleTrackLike(track: TrackEntity) {
        viewModelScope.launch {
            dao.setTrackLiked(track.id, !track.liked)
        }
    }

    fun moveTrackToTrash(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.moveTrackToTrash(track.id)
            emitToast("« ${track.title} » déplacé dans la corbeille")
        }
    }

    fun restoreFromTrash(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.restoreTrackFromTrash(track.id)
            emitToast("« ${track.title} » restauré")
        }
    }

    fun deletePermanently(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.permanentlyDeleteTrack(track.id)
            emitToast("Supprimé définitivement")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = downloadManager.emptyTrash()
            emitToast("Corbeille vidée ($count fichiers supprimés)")
        }
    }

    fun saveTrackMetadata(
        track: TrackEntity,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        trackNumber: Int,
        year: String
    ) {
        viewModelScope.launch {
            dao.updateTrackMetadata(
                id = track.id,
                title = title.trim().ifBlank { track.title },
                artist = artist.trim().ifBlank { track.artist },
                album = album.trim(),
                albumArtist = albumArtist.trim().ifBlank { artist.trim() },
                trackNumber = trackNumber.coerceAtLeast(0),
                releaseYear = year.trim(),
                songKey = SongIdentity.buildKey(artist, title)
            )
            emitToast("Métadonnées mises à jour")
        }
    }

    suspend fun searchLyricsForTrack(title: String, artist: String): List<LyricsPayload> =
        LyricsEngine.searchLyricsCandidates(title, artist)

    fun applyLyricsToTrack(trackId: String, payload: LyricsPayload) {
        viewModelScope.launch {
            dao.updateLyrics(trackId, payload.syncedLrc, payload.plainLyrics)
            playerController.refreshLyricsForTrack(trackId, payload.syncedLrc, payload.plainLyrics)
            emitToast("Paroles enregistrées (${payload.provider})")
        }
    }

    // --- Discover, Charts & Similar (`DiscoverView.vue`, `ChartsView.vue`, `SimilarView.vue`) ---
    fun loadDiscoverAndCharts(countryOverride: String? = null) {
        _discoverState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val cc = countryOverride ?: settings.value.countryCode
            val countryDef = async(Dispatchers.IO) { ItunesClient.getCountryTopSongs(cc, 25) }
            val globalDef = async(Dispatchers.IO) { DeezerClient.getGlobalChart() }
            val countrySongs = countryDef.await()
            val (globalSongs, topAlbums) = globalDef.await()
            _discoverState.update {
                it.copy(
                    isLoading = false,
                    countryTopSongs = countrySongs,
                    globalTopSongs = globalSongs,
                    topAlbums = topAlbums
                )
            }
        }
    }

    fun loadSimilarForArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.isEmpty()) return
        _discoverState.update { it.copy(similarSeedArtist = clean, isSimilarLoading = true) }
        viewModelScope.launch {
            val (artists, songs) = DeezerClient.findSimilarForArtistName(clean)
            _discoverState.update {
                it.copy(
                    isSimilarLoading = false,
                    similarArtists = artists,
                    similarSongs = songs
                )
            }
        }
    }

    // --- Watch / Monitor (`MonitorView.vue` & `downtify/monitor.py`) ---
    fun watchUrl(rawUrl: String) {
        viewModelScope.launch {
            val res = UrlAndCsvResolver.resolveUrl(rawUrl).getOrNull()
            if (res == null || (res.kind != LinkKind.PLAYLIST && res.kind != LinkKind.ARTIST)) {
                emitToast("Collez un lien de Playlist ou d'Artiste Spotify / Deezer / YouTube Music.")
                return@launch
            }
            val playlistId = if (res.kind == LinkKind.PLAYLIST) {
                downloadManager.getOrCreateLocalPlaylist(
                    name = res.title,
                    sourceUrl = res.sourceUrl,
                    coverUrl = res.coverUrl,
                    expectedCount = res.tracks.size
                ).playlistId
            } else {
                0L
            }
            val watch = WatchItemEntity(
                kind = res.kind.name,
                name = res.title,
                sourceUrl = res.sourceUrl,
                coverUrl = res.coverUrl.ifBlank { res.mosaicCovers.firstOrNull().orEmpty() },
                targetPlaylistId = playlistId,
                lastKnownCount = res.tracks.size,
                lastCheckedAt = System.currentTimeMillis()
            )
            dao.upsertWatchItem(watch)
            val summary = downloadManager.enqueueBatch(res.tracks, targetPlaylistId = playlistId)
            emitToast("« ${res.title} » ajouté à la surveillance (${summary.queuedNew} nouveaux)")
        }
    }

    fun syncWatchItem(item: WatchItemEntity) {
        viewModelScope.launch {
            val res = UrlAndCsvResolver.resolveUrl(item.sourceUrl).getOrNull()
            if (res == null) {
                emitToast("Impossible de synchroniser « ${item.name} »")
                return@launch
            }
            val summary = downloadManager.enqueueBatch(res.tracks, targetPlaylistId = item.targetPlaylistId)
            dao.upsertWatchItem(
                item.copy(
                    lastKnownCount = res.tracks.size,
                    lastSyncedNewCount = summary.queuedNew,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
            emitToast("Sync « ${item.name} » : ${summary.queuedNew} nouveaux · ${summary.linkedExisting} liés")
        }
    }

    fun syncAllWatchItems() {
        viewModelScope.launch {
            val items = dao.getAllWatchItems()
            if (items.isEmpty()) {
                emitToast("Aucun élément surveillé")
                return@launch
            }
            items.forEach { syncWatchItem(it) }
        }
    }

    fun removeWatchItem(watchId: Long) {
        viewModelScope.launch { dao.deleteWatchItem(watchId) }
    }

    // --- Podcasts (`PodcastsView.vue` & `PodcastShowView.vue`) ---
    fun setPodcastQuery(q: String) {
        _podcastState.update { it.copy(query = q) }
    }

    fun searchPodcasts() {
        val q = _podcastState.value.query.trim()
        if (q.isEmpty()) return
        _podcastState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val shows = PodcastRepository.searchPodcasts(q)
            _podcastState.update { it.copy(isLoading = false, searchResults = shows) }
        }
    }

    fun openPodcastShow(show: PodcastShow) {
        _podcastState.update { it.copy(activeShow = show, isShowLoading = true, activeEpisodes = emptyList()) }
        viewModelScope.launch {
            val loaded = PodcastRepository.fetchEpisodes(show.feedUrl, show.title, show.artworkUrl)
            if (loaded != null) {
                _podcastState.update {
                    it.copy(isShowLoading = false, activeShow = loaded.first, activeEpisodes = loaded.second)
                }
            } else {
                _podcastState.update { it.copy(isShowLoading = false) }
                emitToast("Impossible de charger ce flux RSS")
            }
        }
    }

    fun closePodcastShow() {
        _podcastState.update { it.copy(activeShow = null, activeEpisodes = emptyList()) }
    }

    fun togglePodcastSubscription(show: PodcastShow) {
        viewModelScope.launch {
            val isSub = podcastSubs.value.any { it.feedUrl == show.feedUrl }
            if (isSub) {
                dao.deletePodcastSub(show.feedUrl)
                emitToast("Désabonné de « ${show.title} »")
            } else {
                dao.upsertPodcastSub(
                    PodcastSubEntity(
                        feedUrl = show.feedUrl,
                        title = show.title,
                        author = show.author,
                        artworkUrl = show.artworkUrl,
                        description = show.description
                    )
                )
                emitToast("Abonné à « ${show.title} »")
            }
        }
    }

    fun downloadPodcastEpisode(episode: PodcastEpisode) {
        val song = CatalogSong(
            id = "pod:${episode.guid.hashCode()}",
            title = episode.title,
            artists = listOf(episode.showTitle),
            albumName = episode.showTitle,
            coverUrl = episode.showArtworkUrl,
            durationSec = episode.durationSec,
            sourceUrl = episode.audioUrl
        )
        viewModelScope.launch {
            downloadManager.enqueueSingle(song, audioOverride = episode.audioUrl)
            emitToast("Épisode ajouté aux téléchargements")
        }
    }

    // --- Self-Update Wiring (`AppUpdater.kt` preserved verbatim) ---
    fun checkForAppUpdates(context: Context, silentWhenUpToDate: Boolean = false) {
        _updateState.update { it.copy(isChecking = true, statusMessage = "Vérification GitHub Releases…") }
        viewModelScope.launch {
            when (val res = AppUpdater.checkForUpdates(context)) {
                is UpdateCheckResult.Available -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = res.release,
                            statusMessage = "Nouvelle version ${res.release.tagName} disponible !"
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = null,
                            statusMessage = "Vous utilisez la dernière version (${res.currentVersion})"
                        )
                    }
                    if (!silentWhenUpToDate) {
                        emitToast("Loadtify est à jour (${res.currentVersion})")
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(isChecking = false, statusMessage = res.message)
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, release: AppReleaseInfo) {
        val asset = release.selectedAsset ?: return
        _updateState.update { it.copy(isDownloadingApk = true, downloadProgress = 0f, statusMessage = "Téléchargement de ${asset.name}…") }
        viewModelScope.launch {
            AppUpdater.downloadReleaseApk(context, asset) { pct ->
                _updateState.update { it.copy(downloadProgress = pct) }
            }.onSuccess { apkFile ->
                _updateState.update {
                    it.copy(
                        isDownloadingApk = false,
                        downloadProgress = 100f,
                        downloadedApk = apkFile,
                        statusMessage = "APK vérifié — prêt à installer"
                    )
                }
                triggerApkInstall(context, apkFile)
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isDownloadingApk = false,
                        statusMessage = err.message ?: "Échec du téléchargement de la mise à jour"
                    )
                }
            }
        }
    }

    fun triggerApkInstall(context: Context, apkFile: File) {
        when (val prep = AppUpdater.prepareInstall(context, apkFile)) {
            is ApkInstallPreparation.Ready -> context.startActivity(prep.installIntent)
            is ApkInstallPreparation.NeedsUnknownSourcesPermission -> {
                emitToast("Autorisez l'installation depuis cette source puis relancez.")
                context.startActivity(prep.settingsIntent)
            }
            is ApkInstallPreparation.ConflictDetected -> {
                _updateState.update { it.copy(statusMessage = prep.reason) }
                emitToast(prep.reason)
            }
        }
    }

    // --- Settings Shortcuts ---
    fun setAudioFormat(fmt: AudioFormat) = viewModelScope.launch { settingsStore.setAudioFormat(fmt) }
    fun setArtworkPref(pref: ArtworkPreference) = viewModelScope.launch { settingsStore.setArtworkPreference(pref) }
    fun setMaxDurationMin(min: Int) = viewModelScope.launch { settingsStore.setMaxTrackDurationMinutes(min) }
    fun setSaveLrc(enabled: Boolean) = viewModelScope.launch { settingsStore.setSaveSyncedLrcSidecar(enabled) }
    fun setExportPublicMusic(enabled: Boolean) = viewModelScope.launch { settingsStore.setExportPublicMusicFolder(enabled) }
    fun setConcurrentDownloads(n: Int) = viewModelScope.launch { settingsStore.setConcurrentDownloads(n) }
    fun setCountryCode(cc: String) = viewModelScope.launch {
        settingsStore.setCountryCode(cc)
        loadDiscoverAndCharts(cc)
    }
    fun setYoutubeCookies(txt: String) = viewModelScope.launch {
        settingsStore.setYoutubeCookies(txt)
        emitToast("Cookies YouTube enregistrés")
    }
    fun setCustomGeniusToken(tok: String) = viewModelScope.launch {
        settingsStore.setCustomGeniusToken(tok)
        emitToast("Jeton Genius enregistré")
    }

    companion object {
        fun factory(app: LoadtifyApp): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(app, app.container) as T
            }
        }
    }
}
